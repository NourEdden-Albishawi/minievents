package net.playjfg.bosses.reaver.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.5f, 1.5f);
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
        Location ground = Fx.ground(player.getLocation(), 1, 6);
        landing = ground == null ? player.getLocation() : ground;
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null || landing == null) return end(fight);

        int windup = Math.max(0, settings.windupTicks), flight = Math.max(4, settings.flightTicks);
        if (ticks % 2 == 0) Fx.circle(landing, settings.radius, Fx.BLOOD);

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
            boss.getWorld().playSound(from, Sound.ENTITY_BREEZE_JUMP, 2f, 0.5f);
        }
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
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
        at.getWorld().playSound(at, Sound.ITEM_MACE_SMASH_GROUND, 2f, 0.7f);
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 2, 0.6, 0.2, 0.6, 0);
        Material ground = at.clone().subtract(0, 0.5, 0).getBlock().getType();
        DisplayFx.debris(fight, at, (ground.isSolid() ? ground : Material.NETHER_WART_BLOCK).createBlockData(), 12, settings.radius);

        for (Player player : fight.fighters(settings.radius + 4)) {
            Vector to = BossMoves.toward(boss, player.getLocation());
            if (to.length() > settings.radius || Math.abs(player.getY() - at.getY()) > 3) continue;
            fight.hurt(player, frenzy.scale(settings.damage));
            if (settings.knockup > 0) player.setVelocity(player.getVelocity().setY(settings.knockup));
        }
    }

    private static boolean end(@NotNull BossFight fight) {
        fight.holdTarget(false);
        fight.stopAnimation("leap");
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        end(fight);
    }
}
