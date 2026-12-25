package net.playjfg.bosses.core.fx;

import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/** Where a piece of an effect is, how large it is and how it's turned. In blocks, relative to where it was made. */
public final class Pose {

    private Pose() {}

    /** A block with its middle at this point. */
    public static @NotNull Transformation block(float x, float y, float z, float wide, float high, float deep, @NotNull Quaternionf turn) {
        Vector3f corner = turn.transform(new Vector3f(-wide / 2, -high / 2, -deep / 2)).add(x, y, z);
        return new Transformation(corner, new Quaternionf(turn), new Vector3f(wide, high, deep), new Quaternionf());
    }

    /** A block that stands on this point. */
    public static @NotNull Transformation standing(float x, float y, float z, float wide, float high, float deep, @NotNull Quaternionf turn) {
        Vector3f corner = turn.transform(new Vector3f(-wide / 2, 0, -deep / 2)).add(x, y, z);
        return new Transformation(corner, new Quaternionf(turn), new Vector3f(wide, high, deep), new Quaternionf());
    }

    /** An item with its middle at this point. */
    public static @NotNull Transformation item(float x, float y, float z, float size, @NotNull Quaternionf turn) {
        return new Transformation(new Vector3f(x, y, z), new Quaternionf(turn), new Vector3f(size), new Quaternionf());
    }

    /** A bar from one point to another. */
    public static @NotNull Transformation bar(@NotNull Vector3f from, @NotNull Vector3f to, float wide, float high) {
        Vector3f way = new Vector3f(to).sub(from), middle = new Vector3f(from).add(to).div(2);
        return block(middle.x, middle.y, middle.z, Math.max(0.001f, way.length()), high, wide, along(way));
    }

    /** Turned so that its width runs along this direction. Otherwise it lies flat. */
    public static @NotNull Quaternionf along(@NotNull Vector3f way) {
        if (way.lengthSquared() < 1e-8f) return new Quaternionf();
        Vector3f x = new Vector3f(way).normalize(), z = new Vector3f(x).cross(0, 1, 0);
        if (z.lengthSquared() < 1e-6f) z.set(0, 0, 1); // straight up or down
        return axes(x, z.normalize());
    }

    /** Turned so that its width and its depth point this way. They have to be of length 1, and at right angles. */
    static @NotNull Quaternionf axes(@NotNull Vector3f wide, @NotNull Vector3f deep) {
        return new Quaternionf().setFromNormalized(new Matrix3f(wide, new Vector3f(deep).cross(wide), deep));
    }

    /** Turned in any direction. */
    public static @NotNull Quaternionf tumbled() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new Quaternionf().rotateXYZ((float) random.nextDouble(Math.PI * 2), (float) random.nextDouble(Math.PI * 2), (float) random.nextDouble(Math.PI * 2));
    }

    /** A turn around any axis, at most this far. Less than half a circle, or the game takes the shorter way. */
    static @NotNull Quaternionf spin(float most) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vector3f axis = new Vector3f((float) random.nextDouble(-1, 1), (float) random.nextDouble(0.1, 1), (float) random.nextDouble(-1, 1)).normalize();
        return new Quaternionf().rotationAxis(most * (float) random.nextDouble(0.4, 1), axis);
    }

    static @NotNull Quaternionf spinY(float angle) {
        return new Quaternionf().rotationY(angle);
    }

    /** Standing upright, facing anywhere. */
    public static @NotNull Quaternionf turned() {
        return new Quaternionf().rotateY((float) ThreadLocalRandom.current().nextDouble(Math.PI * 2));
    }

    static @NotNull Vector3f vector(@NotNull Vector vector) {
        return new Vector3f((float) vector.getX(), (float) vector.getY(), (float) vector.getZ());
    }
}
