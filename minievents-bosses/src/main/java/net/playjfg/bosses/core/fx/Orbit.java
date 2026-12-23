package net.playjfg.bosses.core.fx;

import net.playjfg.bosses.core.BossFight;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * A ring of block displays that circles a moving point (the boss). Call update() every tick on
 * the boss's thread, and remove() when done.
 */
public final class Orbit {

    private final BossFight fight;
    private final List<BlockDisplay> pieces = new ArrayList<>();
    private final float sizeX, sizeY, sizeZ;

    /** @param sizeX sizeY sizeZ the size of each piece; a thin sizeZ makes flat plates facing outward */
    public Orbit(@NotNull BossFight fight, @NotNull Location at, @NotNull BlockData block, int count,
          float sizeX, float sizeY, float sizeZ) {
        this.fight = fight;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        if (!fight.settings().visuals().enabled) return;
        for (int i = 0; i < count; i++) {
            BlockDisplay piece = fight.spawnTracked(at, BlockDisplay.class, d -> {
                d.setBlock(block);
                d.setTeleportDuration(1);
            });
            if (piece != null) pieces.add(piece);
        }
    }

    /**
     * @param center   where the ring is centered (it follows this point)
     * @param angle    rotation of the whole ring, in radians
     * @param radius   distance of each piece from the center
     * @param height   how far above center the ring sits
     * @param smoothTicks how long the movement to this pose takes
     */
    public void update(@NotNull Location center, double angle, double radius, double height, int smoothTicks) {
        for (int i = 0; i < pieces.size(); i++) {
            BlockDisplay piece = pieces.get(i);
            if (!piece.isValid()) continue;
            double a = angle + (Math.PI * 2 / pieces.size()) * i;
            Matrix4f matrix = new Matrix4f()
                    .translate(0, (float) height, 0)
                    .rotateY((float) a)
                    .translate(0, 0, (float) radius)
                    .scale(sizeX, sizeY, sizeZ)
                    .translate(-0.5f, -0.5f, -0.5f);
            piece.teleportAsync(center);
            piece.setInterpolationDelay(0);
            piece.setInterpolationDuration(smoothTicks);
            piece.setTransformationMatrix(matrix);
        }
    }

    public @NotNull List<BlockDisplay> pieces() {
        return List.copyOf(pieces);
    }

    public void remove() {
        for (BlockDisplay piece : pieces) fight.removeLater(piece, 0);
        pieces.clear();
    }
}
