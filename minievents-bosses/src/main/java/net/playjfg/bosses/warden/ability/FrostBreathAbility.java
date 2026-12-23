package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.concurrent.ThreadLocalRandom;

/** A cone of freezing air in one fixed direction. Sidestep it, or stand behind something solid. */
public final class FrostBreathAbility implements BossAbility {

    private final BossesConfig.FrostBreath settings;
    private final Frostbite frostbite;
    private Vector direction = new Vector(1, 0, 0);

    public FrostBreathAbility(@NotNull BossesConfig.FrostBreath settings, @NotNull Frostbite frostbite) {
        this.settings = settings;
        this.frostbite = frostbite;
    }

    @Override public @NotNull String id() { return "frost-breath"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        Location at = boss.getLocation();
        // Breathe at the closest player. The direction is fixed from here on, so it can be dodged.
        fight.fighters(settings.range).stream()
                .min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(at)))
                .ifPresentOrElse(p -> direction = p.getLocation().toVector().subtract(at.toVector()), () -> direction = at.getDirection());
        direction.setY(0);
        if (direction.lengthSquared() < 0.01) direction = new Vector(1, 0, 0);
        direction.normalize();

        fight.freeze(true);
        fight.animate("breath", Math.max(1, settings.windupTicks));
        boss.setRotation(new Location(at.getWorld(), 0, 0, 0).setDirection(direction).getYaw(), 10);
        at.getWorld().playSound(at, Sound.ENTITY_BREEZE_INHALE, 2f, 0.5f);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;
        int windup = Math.max(1, settings.windupTicks);
        Location feet = boss.getLocation();

        if (ticks < windup) {
            if (ticks % 4 == 1) edges(feet);
            return false;
        }
        int breath = ticks - windup;
        if (breath >= Math.max(1, settings.durationSeconds) * 20) {
            cancel(fight);
            return true;
        }

        blow(feet, boss.getHeight() * 0.75);
        if (breath % 8 == 0) feet.getWorld().playSound(feet, Sound.ENTITY_BREEZE_SHOOT, 1.5f, 0.6f);
        if (breath % 20 == 5) {
            for (Player player : fight.fighters(settings.range + 1)) {
                if (!inCone(player, feet) || !boss.hasLineOfSight(player)) continue;
                fight.hurt(player, settings.damagePerSecond);
                frostbite.add(player, settings.stacksPerSecond);
            }
        }
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.freeze(false);
        fight.stopAnimation("breath");
    }

    private double halfAngle() {
        return Math.toRadians(Math.clamp(settings.angle, 5, 180) / 2);
    }

    private boolean inCone(@NotNull Player player, @NotNull Location from) {
        Vector to = player.getLocation().toVector().subtract(from.toVector());
        if (Math.abs(to.getY()) > 5) return false;
        to.setY(0);
        double distance = to.length();
        if (distance > settings.range) return false;
        return distance < 1 || to.angle(direction) <= halfAngle();
    }

    /** Shows where the cone will be. */
    private void edges(@NotNull Location feet) {
        for (double side : new double[]{-halfAngle(), halfAngle()}) {
            Vector edge = direction.clone().rotateAroundY(side);
            for (double d = 1; d <= settings.range; d += 0.6) {
                feet.getWorld().spawnParticle(Particle.DUST, feet.clone().add(edge.clone().multiply(d)).add(0, 0.2, 0),
                        1, 0, 0, 0, 0, IceFx.FROST);
            }
        }
    }

    private void blow(@NotNull Location feet, double mouthHeight) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 10; i++) {
            Vector way = direction.clone().rotateAroundY(random.nextDouble(-halfAngle(), halfAngle()));
            double distance = random.nextDouble(0.5, Math.max(1, settings.range));
            // From the mouth down to the ground at the far end.
            Location at = feet.clone().add(way.clone().multiply(distance));
            at.add(0, mouthHeight * (1 - 0.8 * distance / Math.max(1, settings.range)), 0);
            // Count 0 = the offset is a direction and the last number is the speed.
            at.getWorld().spawnParticle(i % 3 == 0 ? Particle.CLOUD : Particle.SNOWFLAKE, at, 0, way.getX(), -0.1, way.getZ(), 0.35);
        }
    }
}
