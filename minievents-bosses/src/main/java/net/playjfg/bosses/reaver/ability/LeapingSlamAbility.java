package net.playjfg.bosses.reaver.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Jumps onto the farthest player, so running away doesn't work for long. The circle shows where he lands. */
public final class LeapingSlamAbility implements BossAbility {

    /** How long he may keep falling after the jump should have ended, for example into a pit. */
    private static final int MAX_FALL_TICKS = 30;

    private final BossesConfig.LeapingSlam settings;
    private final Frenzy frenzy;
    private @Nullable UUID victim;
    private @Nullable Location from;
    private @Nullable Location landing;
    /** Follows the player until he jumps, then shows where he comes down. */
    private @Nullable Orbit circle;

    public LeapingSlamAbility(@NotNull BossesConfig.LeapingSlam settings, @NotNull Frenzy frenzy) {
        this.settings = settings;
        this.frenzy = frenzy;
    }

    @Override public @NotNull String id() { return "leaping-slam"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    /** Sent from start() instead, because it names the player. */
    @Override public @Nullable String message() { return null; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !targets(fight).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        victim = null;
        from = null;
        landing = null;
        Mob boss = fight.boss();
        if (boss == null) return;
        Player farthest = null;
        double best = -1;
        for (Player player : targets(fight)) {
            double distance = BossMoves.toward(boss, player.getLocation()).lengthSquared();
            if (distance <= best) continue;
            best = distance;
            farthest = player;
        }
        if (farthest == null) return;
        victim = farthest.getUniqueId();
        aimAt(farthest);
        fight.holdTarget(true);
        fight.animate("leap", Math.max(1, settings.windupTicks));
        fight.announce(settings.message, Placeholder.unparsed("player", farthest.getName()));
        fight.roar();
        circle = Orbit.circle(fight.fx(), landing, settings.radius, BloodFx.MARK);
    }

    private @NotNull List<Player> targets(@NotNull BossFight fight) {
        return fight.fighters(settings.range).stream().filter(player -> inLeash(fight, player)).toList();
    }

    /** Jumping past his leash would only get him teleported back. */
    private static boolean inLeash(@NotNull BossFight fight, @NotNull Player player) {
        double leash = fight.settings().boss().leashRadius;
        return leash <= 0 || player.getLocation().distanceSquared(fight.getAnchorLocation()) <= leash * leash;
    }

    private void aimAt(@NotNull Player player) {
        Location ground = Ground.at(player.getLocation(), 1, 6);
        landing = ground == null ? player.getLocation() : ground;
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null || landing == null) return end(fight);

        int windup = Math.max(0, settings.windupTicks), flight = Math.max(4, settings.flightTicks);
        Orbit ring = circle;
        if (ring != null && ticks % 2 == 0) ring.update(landing, ticks * 0.06, settings.radius, 0.1, 2);

        if (ticks <= windup) {
            boss.getPathfinder().stopPathfinding();
            Player player = BossMoves.find(fight, victim, settings.range + 10);
            if (player != null && inLeash(fight, player)) aimAt(player);
            BossMoves.face(boss, BossMoves.toward(boss, landing));
            return false;
        }

        int air = ticks - windup;
        if (from == null) {
            from = boss.getLocation();
            fight.sound("leaping-slam-jump", from);
            fight.fx().burst(from.clone().add(0, 0.2, 0), 8, 2, Look.ground(from), BloodFx.DARK);
            fight.ground().shake(from, 2.5, 0.4, 12);
            fight.marks().closing(landing, settings.radius, flight, BloodFx.MARK);
        }
        if (air % 2 == 0) fight.fx().fly(boss.getLocation().add(0, 1, 0), boss.getLocation(), 8, 0.45f, air % 4 == 0 ? BloodFx.BLOOD : BloodFx.DARK);
        if (air <= flight) {
            // Steers towards the next point of the arc from wherever he is now, so he ends up on the circle.
            double t = (double) air / flight;
            Vector next = from.toVector().multiply(1 - t).add(landing.toVector().multiply(t));
            next.setY(next.getY() + Math.max(0, settings.arcHeight) * 4 * t * (1 - t));
            Vector step = next.subtract(boss.getLocation().toVector());
            if (step.length() > 3) step.normalize().multiply(3); // something is in the way
            boss.setVelocity(step);
            return false;
        }
        if (!boss.isOnGround() && air < flight + MAX_FALL_TICKS) return false;
        land(fight, boss);
        return end(fight);
    }

    /** Hits where he really came down, which is not the circle if a wall stopped him. */
    private void land(@NotNull BossFight fight, @NotNull Mob boss) {
        Location at = boss.getLocation();
        boss.setVelocity(new Vector());
        boss.swingMainHand();
        fight.animate("land", 0);
        fight.sound("leaping-slam-hit", at);
        fight.fx().flash(at.clone().add(0, 0.5, 0), 2.2f, BloodFx.GLASS, BloodFx.GLOW);
        fight.fx().burst(at.clone().add(0, 0.3, 0), 14, settings.radius, Look.ground(at), BloodFx.DARK);
        fight.ground().wave(at, 1.2, settings.radius + 2, 0.9, 1, 60);
        BloodFx.veins(fight, at, 7, settings.radius + 1, 36);
        BloodFx.spikes(fight, at, 1.5, settings.radius, 8, 1.7);

        for (Player player : fight.fighters(settings.radius + 4)) {
            Vector to = BossMoves.toward(boss, player.getLocation());
            if (to.length() > settings.radius || Math.abs(player.getY() - at.getY()) > 3) continue;
            fight.hurt(player, frenzy.scale(settings.damage));
            if (settings.knockup > 0) player.setVelocity(player.getVelocity().setY(settings.knockup));
        }
    }

    private boolean end(@NotNull BossFight fight) {
        Orbit ring = circle;
        circle = null;
        if (ring != null) ring.remove();
        fight.holdTarget(false);
        fight.stopAnimation("leap");
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        end(fight);
    }
}
