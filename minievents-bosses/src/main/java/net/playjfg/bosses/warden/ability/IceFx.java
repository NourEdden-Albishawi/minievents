package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.core.fx.Fx;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/** Ice effects shared by the Warden's abilities. Only displays and particles: blocks are never changed. */
final class IceFx {

    static final Particle.DustOptions FROST = new Particle.DustOptions(Color.fromRGB(0x8FD8FF), 1.3f);

    private IceFx() {}

    /** The ground at or just below a spot, or null if there is none close by. */

    static @Nullable Location ground(@NotNull Location at, int up, int down) {
        return Fx.ground(at, up, down);
    }
    static void circle(@NotNull Location center, double radius) {
        circle(center, radius, FROST);
    }


    static void circle(@NotNull Location center, double radius, @NotNull Particle.DustOptions dust) {
        Fx.circle(center, radius, dust);
    }
    /** One ice spike that shoots out of the ground, stays for a moment, then sinks back. */
    static void spike(@NotNull BossFight fight, @NotNull Location base, float height, float width) {
        if (!fight.settings().visuals().enabled) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Quaternionf tilt = new Quaternionf().rotateXYZ((float) random.nextDouble(-0.3, 0.3),
                (float) random.nextDouble(Math.PI), (float) random.nextDouble(-0.3, 0.3));
        Material ice = random.nextInt(3) == 0 ? Material.BLUE_ICE : Material.PACKED_ICE;

        BlockDisplay spike = fight.spawnTracked(base, BlockDisplay.class, d -> {
            d.setBlock(ice.createBlockData());
            d.setTransformation(pose(tilt, width, 0.01f));
        });
        if (spike == null) return;
        spike.getScheduler().runDelayed(fight.plugin(), t -> DisplayFx.animate(spike, 3, pose(tilt, width, height)), null, 1L);
        spike.getScheduler().runDelayed(fight.plugin(), t -> DisplayFx.animate(spike, 8, pose(tilt, width, 0.01f)), null, 18L);
        fight.removeLater(spike, 27L);
    }

    /** Stands on the entity's position, starting a little below the ground. */
    private static @NotNull Transformation pose(@NotNull Quaternionf tilt, float width, float height) {
        Vector3f corner = tilt.transform(new Vector3f(-width / 2, -0.2f, -width / 2));
        return new Transformation(corner, new Quaternionf(tilt), new Vector3f(width, height, width), new Quaternionf());
    }
}
