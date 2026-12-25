package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
        showEdges(fight, at);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;
        int windup = Math.max(1, settings.windupTicks);
        Location feet = boss.getLocation();

        Location mouth = feet.clone().add(0, boss.getHeight() * 0.75, 0).add(direction.clone().multiply(boss.getWidth() * 0.6));

        if (ticks < windup) {
            // He breathes in: the air in front of him flies into his mouth.
            if (ticks % 2 == 0) {
                Vector way = somewhere();
                fight.fx().fly(mouth.clone().add(way.multiply(settings.range * 0.6)).add(0, -0.8, 0), mouth, 8, 0.35f, IceFx.SNOW);
            }
            return false;
        }
        int breath = ticks - windup;
        if (breath >= Math.max(1, settings.durationSeconds) * 20) {
            cancel(fight);
            return true;
        }

        if (breath == 0) fight.fx().flash(mouth, 1.4f, IceFx.WHITE, IceFx.LIGHT);
        if (breath % 10 == 0) fight.sound("frost-breath-blow", mouth);
        blow(fight, mouth, boss.getHeight() * 0.75);
        if (breath % 6 == 2) freezeGround(fight, feet);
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

    /** One direction inside of the cone. */
    private @NotNull Vector somewhere() {
        return direction.clone().rotateAroundY(ThreadLocalRandom.current().nextDouble(-halfAngle(), halfAngle()));
    }

    /** Shows where the cone is, from before it starts until it's over. */
    private void showEdges(@NotNull BossFight fight, @NotNull Location feet) {
        int all = Math.max(1, settings.windupTicks) + Math.max(1, settings.durationSeconds) * 20;
        for (double side : new double[]{-halfAngle(), halfAngle()}) {
            Vector edge = direction.clone().rotateAroundY(side);
            List<Location> points = new ArrayList<>();
            for (double d = 1; d <= settings.range; d++) {
                Location spot = feet.clone().add(edge.clone().multiply(d)), ground = Ground.at(spot, 2, 3);
                points.add(ground == null ? spot : ground);
            }
            if (points.size() > 1) fight.marks().line(points, all, 0.2f, IceFx.MARK);
        }
    }

    /** Snow and ice shoot out of his mouth. They get larger on their way down to the ground. */
    private void blow(@NotNull BossFight fight, @NotNull Location mouth, double high) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 3; i++) {
            Vector way = somewhere().multiply(Math.max(1, settings.range) * random.nextDouble(0.75, 1));
            float x = (float) way.getX(), y = (float) (-high * random.nextDouble(0.45, 1)), z = (float) way.getZ();
            float size = (float) random.nextDouble(0.45, 1);
            Quaternionf turn = Pose.tumbled(), later = new Quaternionf(turn).rotateXYZ(1.4f, 0.8f, 0);
            Look look = i == 0 ? IceFx.ICE : IceFx.SNOW;
            fight.fx().piece(mouth, look, Pose.block(0, 0, 0, 0.12f, 0.12f, 0.12f, turn))
                    .to(6, Pose.block(x, y, z, size, size, size, later))
                    .to(4, Pose.block(x * 1.1f, y, z * 1.1f, 0.01f, 0.01f, 0.01f, later))
                    .gone();
        }
    }

    /** The ground in the cone turns white, and small crystals grow there. */
    private void freezeGround(@NotNull BossFight fight, @NotNull Location feet) {
        double distance = ThreadLocalRandom.current().nextDouble(1.5, Math.max(2, settings.range));
        Location spot = Ground.at(feet.clone().add(somewhere().multiply(distance)), 2, 3);
        if (spot == null) return;
        fight.ground().cover(spot, 1.6, 40, 5, IceFx.SNOW, IceFx.SNOW, IceFx.PACKED);
        fight.ground().spikes(spot, 0, 1.3, 1, 1.1, 24, IceFx.PACKED, IceFx.BLUE);
    }
}
