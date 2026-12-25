package net.playjfg.bosses.core.fx;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * What one piece of an effect looks like: a block or an item.
 *
 * @param bright it shines, also in the dark
 */
public record Look(@Nullable BlockData block, @Nullable ItemStack item, boolean bright) {

    public static @NotNull Look of(@NotNull Material block) {
        return new Look(block.createBlockData(), null, false);
    }

    public static @NotNull Look of(@NotNull BlockData block) {
        return new Look(block, null, false);
    }

    public static @NotNull Look bright(@NotNull Material block) {
        return new Look(block.createBlockData(), null, true);
    }

    public static @NotNull Look item(@NotNull ItemStack item) {
        return new Look(null, item, false);
    }

    /** The block people stand on there, or stone if it isn't a normal one. */
    public static @NotNull Look ground(@NotNull Location at) {
        Block block = Ground.block(at, 1, 3);
        return block == null || !block.getType().isOccluding() ? of(Material.STONE) : of(block.getBlockData());
    }

    /** The block with this name, or the other one if there's no such block. */
    public static @NotNull Look named(@Nullable String name, @NotNull Material otherwise) {
        Material block = name == null ? null : Material.matchMaterial(name);
        return of(block != null && block.isBlock() && !block.isAir() ? block : otherwise);
    }

    static @NotNull Look any(@NotNull Look @NotNull [] looks) {
        return looks[ThreadLocalRandom.current().nextInt(looks.length)];
    }
}
