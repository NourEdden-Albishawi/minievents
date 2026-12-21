package net.playjfg.bosses.titan.ability;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

/** Small particle helpers shared by the abilities. */
final class Fx {

    static final Particle.DustOptions STEEL = new Particle.DustOptions(Color.fromRGB(0xB8C6D1), 1.0f);
    static final Particle.DustOptions MAGNET = new Particle.DustOptions(Color.fromRGB(0x6FA8FF), 0.8f);
    static final Particle.DustOptions CHAIN = new Particle.DustOptions(Color.fromRGB(0x3A3F44), 1.1f);

    private Fx() {}

    /** A dotted particle line between two points in the same world. */
    static void line(@NotNull Location from, @NotNull Location to, double step, @NotNull Particle.DustOptions dust) {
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
}
