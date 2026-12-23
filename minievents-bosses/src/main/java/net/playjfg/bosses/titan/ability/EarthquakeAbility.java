package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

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
        center.getWorld().playSound(center, Sound.ENTITY_RAVAGER_ROAR, 2f, 0.6f);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        if (center == null) return true;
        int windup = Math.max(1, windupTicks);
        World world = center.getWorld();

        if (ticks < windup) {
            if (ticks % 3 == 0) {
                world.spawnParticle(Particle.BLOCK, center, 12, 1.2, 0.1, 1.2, center.clone().subtract(0, 1, 0).getBlock().getBlockData());
            }
            return false;
        }
        if (ticks == windup) {
            fight.freeze(false);
            world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.5f);
            world.playSound(center, Sound.BLOCK_ANVIL_LAND, 2f, 0.5f);
            world.spawnParticle(Particle.EXPLOSION, center, 3, 1, 0.2, 1, 0);
            Block under = center.clone().subtract(0, 1, 0).getBlock();
            DisplayFx.debris(fight, center, under.getType().isAir() ? Material.STONE.createBlockData() : under.getBlockData(), 14, 3);
        }

        double halfWidth = Math.max(0.5, settings.width) / 2;
        double maxRadius = Math.max(1, radius);
        double waveRadius = (ticks - windup) * Math.max(0.05, settings.speed);
        if (waveRadius > maxRadius + halfWidth) return true;

        int ring = (int) Math.floor(waveRadius);
        while (lastRing < ring && lastRing < maxRadius) {
            lastRing++;
            spawnRing(fight, lastRing);
            if (lastRing % 3 == 0) world.playSound(center, Sound.BLOCK_GRAVEL_BREAK, 1.5f, 0.5f);
        }

        if (waveRadius <= maxRadius + halfWidth) {
            for (Player player : fight.fighters(maxRadius + halfWidth + 2)) {
                if (hit.contains(player.getUniqueId()) || !onGround(player)) continue;
                double dx = player.getX() - center.getX();
                double dz = player.getZ() - center.getZ();
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (Math.abs(distance - waveRadius) > halfWidth || distance > maxRadius + halfWidth) continue;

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

            Location column = new Location(center.getWorld(), bx, center.getBlockY(), bz);
            if (!Bukkit.isOwnedByCurrentRegion(column)) continue;
            Block ground = findGround(column);
            if (ground == null) continue;
            launch(fight, ground);
        }
    }

    /** The top solid block near the boss's height in this column, or null. */
    private static @Nullable Block findGround(@NotNull Location column) {
        World world = column.getWorld();
        int x = column.getBlockX(), z = column.getBlockZ(), base = column.getBlockY();
        for (int y = base + 2; y >= base - 4; y--) {
            Block block = world.getBlockAt(x, y, z);
            if (block.isSolid() && !block.getRelative(0, 1, 0).isSolid()) return block;
        }
        return null;
    }

    private void launch(@NotNull BossFight fight, @NotNull Block ground) {
        BlockData data = ground.getBlockData();
        double minRise = Math.max(0, settings.minRise);
        double maxRise = Math.max(minRise, settings.maxRise);
        float rise = (float) (minRise + ThreadLocalRandom.current().nextDouble() * (maxRise - minRise));
        float tilt = (float) Math.toRadians(ThreadLocalRandom.current().nextDouble(-20, 20));

        BlockDisplay display = fight.spawnTracked(ground.getLocation(), BlockDisplay.class, d -> {
            d.setBlock(data);
            d.setTransformation(transform(0.01f, 0f));
        });
        if (display == null) return;

        display.getScheduler().runDelayed(fight.plugin(), t -> {
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(RISE_TICKS);
            display.setTransformation(transform(rise, tilt));
        }, null, 1L);
        display.getScheduler().runDelayed(fight.plugin(), t -> {
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(FALL_TICKS);
            display.setTransformation(transform(0.01f, 0f));
        }, null, 1L + RISE_TICKS);
        fight.removeLater(display, 2L + RISE_TICKS + FALL_TICKS);
    }

    private static @NotNull Transformation transform(float y, float tilt) {
        return new Transformation(
                new Vector3f(0.01f, y, 0.01f),
                new AxisAngle4f(tilt, 1, 0, 1),
                new Vector3f(0.98f, 0.98f, 0.98f),
                new AxisAngle4f());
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
