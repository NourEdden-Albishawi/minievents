package net.playjfg.bosses.core.fx;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Small particle helpers shared by the abilities. */
public final class Fx {

    public static final Particle.DustOptions STEEL = new Particle.DustOptions(Color.fromRGB(0xB8C6D1), 1.0f);
    public static final Particle.DustOptions MAGNET = new Particle.DustOptions(Color.fromRGB(0x6FA8FF), 0.8f);
    public static final Particle.DustOptions CHAIN = new Particle.DustOptions(Color.fromRGB(0x3A3F44), 1.1f);
    public static final Particle.DustOptions BLOOD = new Particle.DustOptions(Color.fromRGB(0xD01010), 1.3f);

    private Fx() {}

    /** A dotted particle line between two points in the same world. */
    public static void line(@NotNull Location from, @NotNull Location to, double step, @NotNull Particle.DustOptions dust) {
        if (!from.getWorld().equals(to.getWorld())) return;
        Vector delta = to.toVector().subtract(from.toVector());
        double length = delta.length();
        if (length < 0.01) return;
        int points = Math.min(80, (int) Math.ceil(length / Math.max(0.1, step)));
        Vector stepVec = delta.multiply(1.0 / points);
        Location at = from.clone();
        for (int i = 0; i <= points; i++) {
            from.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, dust);
            at.add(stepVec);
        }
    }

    /** A dotted circle just above the ground. */
    public static void circle(@NotNull Location center, double radius, @NotNull Particle.DustOptions dust) {
        int points = Math.clamp((int) Math.round(radius * 10), 8, 60);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 / points * i;
            center.getWorld().spawnParticle(Particle.DUST, center.clone().add(Math.cos(angle) * radius, 0.15, Math.sin(angle) * radius),
                    1, 0, 0, 0, 0, dust);
        }
    }

    /** The ground at or just below a spot, or null if there is none close by. */
    public static @Nullable Location ground(@NotNull Location at, int up, int down) {
        if (!Bukkit.isOwnedByCurrentRegion(at)) return null;
        for (int y = at.getBlockY() + up; y >= at.getBlockY() - down; y--) {
            Block block = at.getWorld().getBlockAt(at.getBlockX(), y, at.getBlockZ());
            if (!block.isSolid() || block.getRelative(0, 1, 0).isSolid()) continue;
            Location ground = at.clone();
            ground.setY(block.getBoundingBox().getMaxY());
            ground.setYaw(0);
            ground.setPitch(0);
            return ground;
        }
        return null;
    }
}
