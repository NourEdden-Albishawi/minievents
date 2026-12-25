package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.model.BossModel;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What counts as hitting a boss or a minion. The server only knows a plain box around each mob, and arms, heads and
 * weapons stick out of it. So this checks clicks and arrows against what the player really sees: the 3D model, or the
 * normal mob for players without the pack. The plain box still counts too, so nothing gets harder to hit.
 */
final class Hitboxes {

    /** Around the plain box, because the model glides a moment behind the mob. */
    private static final double BOX_MARGIN = 0.3;
    /** An arrow has landed by then. */
    private static final int FLIGHT_TICKS = 200;
    /** Arrows shot farther away than this never get here. */
    private static final double ARROW_RANGE = 160;
    /** How thick an arrow is for the game when it looks for what's in its way. */
    private static final double ARROW_SIZE = 0.3;

    private record Aim(@NotNull Mob mob, double away) {}

    /** An arrow on its way. */
    private static final class Flight {
        final AbstractArrow arrow;
        final Player shooter;
        /** Where it was shot, until it was checked for the first time. */
        @Nullable Vector start;
        int age;

        Flight(@NotNull AbstractArrow arrow, @NotNull Player shooter, @NotNull Vector start) {
            this.arrow = arrow;
            this.shooter = shooter;
            this.start = start;
        }
    }

    private final BossFight fight;
    private final BossesConfig.Hitboxes settings;
    private final Queue<Flight> shot = new ConcurrentLinkedQueue<>();
    /** Only for the boss's thread. */
    private final List<Flight> flights = new ArrayList<>();

    Hitboxes(@NotNull BossFight fight, @NotNull BossesConfig.Hitboxes settings) {
        this.fight = fight;
        this.settings = settings;
    }

    // ---- Clicks ----

    /** The boss or minion this player points at, or null. On the player's thread. */
    @Nullable Mob aimedAt(@NotNull Player player, double reach) {
        Location eye = player.getEyeLocation();
        Vector from = eye.toVector(), way = eye.getDirection();
        // The way there and back, and everything glides to its new place, which takes a moment too.
        int ago = settings.maxPing <= 0 ? 0 : Math.clamp(player.getPing(), 0, settings.maxPing) / 50 + fight.modelTicks() + 1;
        Aim aim = closest(player, eye.getWorld(), from, way, reach, ago, true);
        if (aim == null) return null;
        return aim.away <= 0 || isFree(eye, way, aim.away) ? aim.mob : null;
    }

    /** Not through walls. */
    private static boolean isFree(@NotNull Location from, @NotNull Vector way, double far) {
        return from.getWorld().rayTraceBlocks(from, way, far, FluidCollisionMode.NEVER, true) == null;
    }

    /** @param click false = for an arrow. The game itself finds those that hit the plain box. */
    private @Nullable Aim closest(@NotNull Player player, @NotNull World world, @NotNull Vector from, @NotNull Vector way,
                                  double most, int ago, boolean click) {
        boolean model = fight.seesModel(player);
        Mob closest = null;
        double away = most;
        for (BossModel look : fight.models()) {
            Mob mob = look.mob();
            if (!Bukkit.isOwnedByCurrentRegion(mob) || !mob.isValid() || !mob.getWorld().equals(world)) continue;
            double hit = settings.fitModel ? look.hit(ago, model, from, way, away, Math.max(0, settings.margin)) : Double.POSITIVE_INFINITY;
            // Whoever sees the normal mob clicks on its plain box by themselves.
            if (click && !player.canSee(mob)) hit = Math.min(hit, plainBox(mob, from, way, away));
            if (hit > away || closest != null && hit == away) continue;
            closest = mob;
            away = hit;
        }
        return closest == null ? null : new Aim(closest, away);
    }

    private static double plainBox(@NotNull Mob mob, @NotNull Vector from, @NotNull Vector way, double most) {
        BoundingBox box = mob.getBoundingBox().expand(BOX_MARGIN);
        if (box.contains(from)) return 0;
        RayTraceResult hit = box.rayTrace(from, way, most);
        return hit == null ? Double.POSITIVE_INFINITY : hit.getHitPosition().distance(from);
    }

    // ---- Arrows and tridents ----

    /** A player has just shot this. On the player's thread. */
    void follow(@NotNull AbstractArrow arrow, @NotNull Player shooter) {
        if (!settings.fitModel || !settings.arrows) return;
        Location at = arrow.getLocation(), boss = fight.whereabouts();
        if (!at.getWorld().equals(boss.getWorld()) || at.distanceSquared(boss) > ARROW_RANGE * ARROW_RANGE) return;
        shot.add(new Flight(arrow, shooter, at.toVector()));
    }

    /** Every tick on the boss's thread, before anything has moved in this tick. */
    void tick() {
        for (Flight flight; (flight = shot.poll()) != null; ) flights.add(flight);
        for (int i = flights.size() - 1; i >= 0; i--) {
            if (check(flights.get(i))) continue;
            // The last one takes its place. Their order doesn't matter.
            Flight last = flights.removeLast();
            if (i < flights.size()) flights.set(i, last);
        }
    }

    /** Looks at the way an arrow is about to fly in this tick. @return false once it doesn't have to be followed anymore */
    private boolean check(@NotNull Flight flight) {
        AbstractArrow arrow = flight.arrow;
        if (++flight.age > FLIGHT_TICKS || !arrow.isValid()) return false;
        if (!Bukkit.isOwnedByCurrentRegion(arrow)) return true;
        if (arrow.isInBlock() || arrow instanceof Trident trident && trident.hasDealtDamage()) return false;

        Location at = arrow.getLocation();
        Vector from = at.toVector(), way = arrow.getVelocity();
        Vector start = flight.start;
        flight.start = null;
        if (start != null) { // it may have flown a bit before this
            way.add(from).subtract(start);
            from = start;
        }
        double far = way.length();
        if (far < 0.01) return true;
        way.multiply(1 / far);

        Aim aim = closest(flight.shooter, at.getWorld(), from, way, far, 0, false);
        if (aim == null) return true;
        if (!arrow.canHitEntity(aim.mob)) return false; // it has already gone through this one
        Location origin = from.toLocation(at.getWorld());
        if (aim.away > 0) {
            if (!isFree(origin, way, aim.away)) return true;
            // Somebody is in front. Whoever it is, the game lets it hit them.
            RayTraceResult other = at.getWorld().rayTraceEntities(origin, way, aim.away, ARROW_SIZE,
                    entity -> entity instanceof LivingEntity && !entity.equals(aim.mob) && arrow.canHitEntity(entity));
            if (other != null) return true;
        }
        arrow.hitEntity(aim.mob, from.add(way.multiply(aim.away)));
        return false;
    }
}
