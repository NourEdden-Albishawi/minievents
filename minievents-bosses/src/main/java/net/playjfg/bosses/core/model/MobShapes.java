package net.playjfg.bosses.core.model;

import org.bukkit.entity.EntityType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * How big the normal mobs look, for players who don't see the 3D models. The game's own box around a mob leaves out its
 * arms, and a ravager's whole head. Taken from the game's models, standing still, at scale 1.
 */
final class MobShapes {

    private static final Map<EntityType, Shape> SHAPES = Map.of(
            EntityType.IRON_GOLEM, new Shape()
                    .box(-9, 21, -6, 18, 12, 11).box(-4.5f, 16, -3, 9, 5, 6).box(-4, 33, -7.5f, 8, 10, 8)
                    .pair(9, 3.5f, -3, 4, 30, 6).pair(1.5f, 0, -3, 6, 16, 5),
            EntityType.STRAY, new Shape()
                    .box(-4, 12, -2, 8, 12, 4).box(-4, 24, -4, 8, 8, 8)
                    .pair(4, 12, -1, 2, 12, 2).pair(1, 0, -1, 2, 12, 2),
            EntityType.ZOMBIFIED_PIGLIN, new Shape()
                    .box(-4, 12, -2, 8, 12, 4).box(-5, 24, -5, 10, 8, 9).pair(4.5f, 25.7f, -2, 3.4f, 4.8f, 4)
                    .pair(4, 12, -2, 4, 12, 4).pair(0, 0, -2, 4, 12, 4),
            EntityType.PILLAGER, new Shape()
                    .box(-3.8f, 11, -2.8f, 7.6f, 12, 5.6f).box(-3.8f, 20.6f, -5.6f, 7.6f, 11.3f, 9.4f)
                    .pair(3.8f, 11, -1.9f, 3.7f, 11.5f, 3.8f).pair(0, 0, -1.9f, 3.8f, 11.3f, 3.8f),
            EntityType.RAVAGER, new Shape()
                    .box(-7, 16, -8, 14, 20, 29).box(-5, 22, -12.5f, 10, 10, 18)
                    .box(-8, 14, -25.5f, 16, 21, 16).box(-2, 13, -29.5f, 4, 8, 4).pair(8, 27, -33, 2, 10, 14.5f)
                    .pair(4, 0, -9, 8, 37, 8).pair(4, 0, 14, 8, 37, 8),
            EntityType.WOLF, new Shape()
                    .box(-4, 7, -6, 8, 7, 6).box(-3, 7, 0, 6, 6, 9).box(-3, 7.5f, -9, 6, 8, 4).box(-1.5f, 7.5f, -12, 3, 3, 4)
                    .box(-1, 4.9f, 7.2f, 2, 7.7f, 6.3f).pair(0.5f, 0, -5, 2, 8, 2).pair(0.5f, 0, 6, 2, 8, 2));

    private MobShapes() {}

    /** @return null for a mob that none of the bosses uses */
    static @Nullable Shape of(@NotNull EntityType mob) {
        return SHAPES.get(mob);
    }
}
