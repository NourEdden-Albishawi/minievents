package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The boss winds up, slams the ground, and a ring-shaped wave rolls outward. The ground blocks along
 * the wave pop up as display entities, so players can see it coming. The world is never changed.
 * Players standing on the ground when the wave passes are hit; jumping over it dodges it.
 */
public final class EarthquakeAbility implements BossAbility {

    private static final int RISE_TICKS = 4;
    private static final int FALL_TICKS = 5;
    private static final int FULL_RINGS = 5;

    private final BossesConfig.Earthquake settings;

    private Location center;
    private int lastRing;
    private final Set<UUID> hit = new HashSet<>();

    private final double radius;
    private final int windupTicks;

    public EarthquakeAbility(@NotNull BossesConfig.Earthquake settings) {
        this(settings, settings.radius, settings.windupTicks);
    }

    /** Same wave with a different reach and wind-up, for other attacks to reuse. */
    public EarthquakeAbility(@NotNull BossesConfig.Earthquake settings, double radius, int windupTicks) {
        this.settings = settings;
        this.radius = radius;
        this.windupTicks = windupTicks;
    }

    @Override public @NotNull String id() { return "earthquake"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        center = boss.getLocation();
        lastRing = 0;
        hit.clear();
        fight.freeze(true);
        fight.animate("slam", Math.max(1, windupTicks));
        fight.roar();
        // The ring closes in on him. When it's there, the wave starts.
        fight.marks().closing(center, 4.5, Math.max(1, windupTicks), TitaniumFx.WARNING);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        if (center == null) return true;
        int windup = Math.max(1, windupTicks);
        if (ticks < windup) {
            if (ticks % 5 == 1) fight.ground().shake(center, 3, 0.2 + 0.3 * ticks / windup, 8);
            return false;
        }
        if (ticks == windup) {
            fight.freeze(false);
            fight.sound("earthquake-hit", center);
            fight.fx().flash(center.clone().add(0, 0.6, 0), 2.4f, TitaniumFx.LIGHT, TitaniumFx.ENERGY);
            fight.fx().burst(center.clone().add(0, 0.3, 0), 16, 4, 3, Look.ground(center));
            fight.ground().cracks(center, 7, Math.min(8, radius), 45, TitaniumFx.CRACK, TitaniumFx.ENERGY);
        }

        double halfWidth = Math.max(0.5, settings.width) / 2;
        double maxRadius = Math.max(1, radius);
        double waveRadius = (ticks - windup) * Math.max(0.05, settings.speed);
        if (waveRadius > maxRadius + halfWidth) return true;

        int ring = (int) Math.floor(waveRadius);
        while (lastRing < ring && lastRing < maxRadius) {
            lastRing++;
            spawnRing(fight, lastRing);
        }

        if (waveRadius <= maxRadius + halfWidth) {
            for (Player player : fight.fighters(maxRadius + halfWidth + 2)) {
                double dx = player.getX() - center.getX();
                double dz = player.getZ() - center.getZ();
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (Math.abs(distance - waveRadius) > halfWidth || distance > maxRadius + halfWidth) continue;
                // Looks at the blocks below them, so only for the few who are inside the wave right now.
                if (hit.contains(player.getUniqueId()) || !onGround(player)) continue;

                hit.add(player.getUniqueId());
                fight.hurt(player, settings.damage);
                Vector push = distance > 0.01 ? new Vector(dx / distance, 0, dz / distance).multiply(0.4) : new Vector();
                player.setVelocity(push.setY(settings.knockup));
            }
        }
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.freeze(false);
    }

    private void spawnRing(@NotNull BossFight fight, int radius) {
        int count = Math.max(8, (int) Math.round(Math.PI * 2 * radius));
        Set<Long> used = new HashSet<>();
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 / count) * i;
            int bx = (int) Math.floor(center.getX() + Math.cos(angle) * radius);
            int bz = (int) Math.floor(center.getZ() + Math.sin(angle) * radius);
            if (!used.add(((long) bx << 32) ^ (bz & 0xffffffffL))) continue;
            // Further out every other block is enough to see the wave coming, and much less work for the players' games.
            if (radius > FULL_RINGS && ((bx + bz) & 1) == 0) continue;

            Block ground = Ground.block(new Location(center.getWorld(), bx, center.getBlockY(), bz), 2, 4);
            if (ground != null) launch(fight, ground);
        }
    }

    /** The ground jumps up here. Players have to see that, or they couldn't jump over the wave. */
    private void launch(@NotNull BossFight fight, @NotNull Block ground) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double least = Math.max(0, settings.minRise), rise = least + random.nextDouble() * Math.max(0, settings.maxRise - least);
        Quaternionf tilt = new Quaternionf().rotationXYZ((float) random.nextDouble(-0.35, 0.35), 0, (float) random.nextDouble(-0.35, 0.35));
        fight.fx().sign(ground.getLocation().add(0.5, 0.5, 0.5), Look.of(ground.getBlockData()), lifted(0, new Quaternionf()))
                .to(RISE_TICKS, lifted((float) rise, tilt))
                .to(FALL_TICKS, lifted(0, new Quaternionf()))
                .gone();
    }

    private static @NotNull Transformation lifted(float up, @NotNull Quaternionf tilt) {
        return Pose.block(0, up, 0, 0.98f, 0.98f, 0.98f, tilt);
    }

    private static boolean onGround(@NotNull Player player) {
        if (player.isFlying() || player.isGliding()) return false;
        // Standing = feet within a hair of the top of the block under them. Mid-jump is well above it.
        Location feet = player.getLocation();
        for (double below : new double[]{0.05, 0.55}) {
            Block block = feet.clone().subtract(0, below, 0).getBlock();
            if (!block.isSolid()) continue;
            double top = block.getBoundingBox().getMaxY();
            return feet.getY() - top < 0.2 && feet.getY() >= top - 0.01;
        }
        return false;
    }
}
