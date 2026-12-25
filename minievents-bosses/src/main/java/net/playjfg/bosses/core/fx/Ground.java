package net.playjfg.bosses.core.fx;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the ground near a spot. Everything is null where this thread may not look. */
public final class Ground {

    private Ground() {}

    /** The ground at or just below a spot, or null if there is none close by. */
    public static @Nullable Location at(@NotNull Location spot, int up, int down) {
        Block block = block(spot, up, down);
        if (block == null) return null;
        Location ground = spot.clone();
        ground.setY(block.getBoundingBox().getMaxY());
        ground.setYaw(0);
        ground.setPitch(0);
        return ground;
    }

    /** The block people would stand on there, or null. */
    public static @Nullable Block block(@NotNull Location spot, int up, int down) {
        if (!Bukkit.isOwnedByCurrentRegion(spot)) return null;
        World world = spot.getWorld();
        int x = spot.getBlockX(), z = spot.getBlockZ(), top = spot.getBlockY() + up, bottom = spot.getBlockY() - down;
        // The world always knows the highest solid block of a column. If nothing is above the spot, that's the one.
        int highest = world.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR);
        if (highest <= top) return highest < bottom ? null : world.getBlockAt(x, highest, z);
        boolean covered = world.getBlockAt(x, top + 1, z).isSolid();
        for (int y = top; y >= bottom; y--) {
            Block block = world.getBlockAt(x, y, z);
            boolean solid = block.isSolid();
            if (solid && !covered) return block;
            covered = solid;
        }
        return null;
    }
}
