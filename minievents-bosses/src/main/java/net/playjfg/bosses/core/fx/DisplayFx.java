package net.playjfg.bosses.core.fx;

import net.playjfg.bosses.core.BossFight;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Short-lived block and item display effects. Every entity is tracked by the fight and removes itself.
 * Call on the boss's thread.
 */
public final class DisplayFx {

    private DisplayFx() {}

    private static boolean on(@NotNull BossFight fight) {
        return fight.settings().visuals().enabled;
    }

    private static int scaled(@NotNull BossFight fight, int count) {
        return Math.max(0, Math.round(count * Math.max(0, fight.settings().visuals().debrisPercent) / 100f));
    }

    /**
     * Small chunks of a block that burst out and up from a point, then shrink away.
     *
     * @param spread how far they fly sideways
     */
    public static void debris(@NotNull BossFight fight, @NotNull Location center, @NotNull BlockData data, int count, double spread) {
        if (!on(fight)) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < scaled(fight, count); i++) {
            float size = (float) random.nextDouble(0.25, 0.55);
            double angle = random.nextDouble(Math.PI * 2);
            float dx = (float) (Math.cos(angle) * random.nextDouble(0.3, 1.0) * spread);
            float dz = (float) (Math.sin(angle) * random.nextDouble(0.3, 1.0) * spread);
            float up = (float) random.nextDouble(0.8, 2.2);
            float spin = (float) random.nextDouble(-Math.PI, Math.PI);

            BlockDisplay chunk = fight.spawnTracked(center, BlockDisplay.class, d -> {
                d.setBlock(data);
                d.setTransformation(cube(0, 0.2f, 0, size, 0));
            });
            if (chunk == null) continue;

            chunk.getScheduler().runDelayed(fight.plugin(), t -> animate(chunk, 6, cube(dx, up, dz, size, spin)), null, 1L);
            chunk.getScheduler().runDelayed(fight.plugin(), t -> animate(chunk, 8, cube(dx * 1.6f, -0.3f, dz * 1.6f, 0.01f, spin * 2)), null, 7L);
            fight.removeLater(chunk, 16L);
        }
    }

    /** Item shards that shoot straight out in a ring to the given radius. */
    public static void shardRing(@NotNull BossFight fight, @NotNull Location center, @NotNull Material item, int count, double radius) {
        if (!on(fight) || count <= 0) return;
        ItemStack stack = new ItemStack(item.isItem() && !item.isAir() ? item : Material.IRON_INGOT);
        float r = (float) radius;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 / count) * i;
            float dx = (float) Math.cos(angle), dz = (float) Math.sin(angle);
            // Point each shard along its path.
            float yaw = (float) (-angle - Math.PI / 2);

            ItemDisplay shard = fight.spawnTracked(center, ItemDisplay.class, d -> {
                d.setItemStack(stack);
                d.setBillboard(Display.Billboard.FIXED);
                d.setTransformation(item(dx * 0.6f, 0, dz * 0.6f, 0.7f, yaw));
            });
            if (shard == null) continue;
            shard.getScheduler().runDelayed(fight.plugin(), t -> animate(shard, 5, item(dx * r, 0.2f, dz * r, 0.7f, yaw)), null, 1L);
            shard.getScheduler().runDelayed(fight.plugin(), t -> animate(shard, 3, item(dx * (r + 1), 0, dz * (r + 1), 0.01f, yaw)), null, 6L);
            fight.removeLater(shard, 11L);
        }
    }


    public static void animate(@NotNull Display display, int ticks, @NotNull Transformation to) {
        if (!display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(to);
    }

    /** A cube of the given size, centered on (x, y, z) relative to the entity. */
    public static @NotNull Transformation cube(float x, float y, float z, float size, float spin) {
        return new Transformation(
                new Vector3f(x - size / 2, y, z - size / 2),
                new AxisAngle4f(spin, 0.3f, 1, 0.2f),
                new Vector3f(size, size, size),
                new AxisAngle4f());
    }

    private static @NotNull Transformation item(float x, float y, float z, float size, float yaw) {
        return new Transformation(
                new Vector3f(x, y, z),
                new AxisAngle4f(yaw, 0, 1, 0),
                new Vector3f(size, size, size),
                new AxisAngle4f((float) (Math.PI / 2), 1, 0, 0));
    }

    /** Settings shortcut for the shell's shard item. */
    public static @NotNull Material material(@NotNull String name, @NotNull Material fallback) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() && !material.isAir() ? material : fallback;
    }
}
