package net.playjfg.bosses.core.model;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The boxes something is made of, for finding out where a line hits it. In pixels, like everything in a {@link Rig}.
 * No server classes here either.
 */
final class Shape {

    /** The answer when a line touches nothing. */
    static final float MISS = Float.POSITIVE_INFINITY;

    private record Box(@NotNull Vector3f low, @NotNull Vector3f high) {}

    private final List<Box> boxes = new ArrayList<>();
    private float radius;

    /** Adds a box. x, y and z are its lowest corner. */
    @NotNull Shape box(float x, float y, float z, float width, float height, float depth) {
        Box box = new Box(new Vector3f(x, y, z), new Vector3f(x + width, y + height, z + depth));
        boxes.add(box);
        Vector3f farthest = new Vector3f(box.low).absolute().max(new Vector3f(box.high).absolute());
        radius = Math.max(radius, farthest.length());
        return this;
    }

    /** The same box on both sides, like arms and legs. */
    @NotNull Shape pair(float x, float y, float z, float width, float height, float depth) {
        return box(x, y, z, width, height, depth).box(-x - width, y, z, width, height, depth);
    }

    boolean isEmpty() {
        return boxes.isEmpty();
    }

    /** How far the boxes reach from 0. */
    float radius() {
        return radius;
    }

    /**
     * Where a line first touches one of the boxes.
     *
     * @param from   where it starts
     * @param way    which way it goes. Distances are counted in lengths of this.
     * @param most   how far it goes
     * @param margin how far around the boxes still counts
     * @return 0 if it starts inside of one, or {@link #MISS}
     */
    float hit(@NotNull Vector3f from, @NotNull Vector3f way, float most, float margin) {
        float closest = MISS;
        for (Box box : boxes) closest = Math.min(closest, hit(box, from, way, Math.min(most, closest), margin));
        return closest;
    }

    /** The line is inside the box while it's between all three pairs of sides at once. */
    private static float hit(@NotNull Box box, @NotNull Vector3f from, @NotNull Vector3f way, float most, float margin) {
        float in = 0, out = most;
        for (int axis = 0; axis < 3; axis++) {
            float start = from.get(axis), step = way.get(axis);
            float low = box.low.get(axis) - margin, high = box.high.get(axis) + margin;
            if (Math.abs(step) < 1e-6f) {
                if (start < low || start > high) return MISS;
                continue;
            }
            float one = (low - start) / step, two = (high - start) / step;
            in = Math.max(in, Math.min(one, two));
            out = Math.min(out, Math.max(one, two));
            if (in > out) return MISS;
        }
        return in;
    }

    /** True if a line comes this close to a point. The quick check before looking at every box. */
    static boolean passes(@NotNull Vector3f point, float distance, @NotNull Vector3f from, @NotNull Vector3f way, float most) {
        float x = point.x - from.x, y = point.y - from.y, z = point.z - from.z;
        float length = way.lengthSquared();
        float nearest = length == 0 ? 0 : Math.clamp((x * way.x + y * way.y + z * way.z) / length, 0, most);
        x -= way.x * nearest;
        y -= way.y * nearest;
        z -= way.z * nearest;
        return x * x + y * y + z * z <= distance * distance;
    }
}
