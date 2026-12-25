package net.playjfg.bosses.core.fx;

import org.bukkit.Location;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows on the ground where an attack is going to land. Players have to see that, so these are always there, even if
 * the effects are off. They're gone by themselves after the given time.
 */
public final class Marks {

    private static final float NOTHING = 0.005f, OVER_GROUND = 0.07f;
    /** How long a dash takes to the place of the next one. In a crowd twice as long. */
    private static final int STEP = 8;

    private final Effects fx;

    public Marks(@NotNull Effects fx) {
        this.fx = fx;
    }

    /** How high the ground is at this point of a circle, seen from its middle. */
    private static float height(@NotNull Location center, double x, double z) {
        Location ground = Ground.at(center.clone().add(x, 0, z), 2, 3);
        return ground == null ? OVER_GROUND : (float) (ground.getY() - center.getY()) + OVER_GROUND;
    }

    /** A dashed circle that turns until the attack lands. */
    public void circle(@NotNull Location center, double radius, int ticks, @NotNull Look look) {
        int parts = parts(radius), step = step();
        float[] heights = heights(center, radius, parts);
        float r = (float) radius;
        for (int i = 0; i < parts; i++) {
            Piece dash = fx.sign(center, look, Effects.arc(i, parts, r, heights[i], NOTHING, 0.6f));
            dash.to(2, Effects.arc(i, parts, r, heights[i], 0.16f, 0.6f));
            int left = ticks - 3, at = i;
            for (; left >= step; left -= step) {
                at++;
                dash.to(step, Effects.arc(at, parts, r, heights[at % parts], 0.16f, 0.6f));
            }
            dash.rest(left).to(2, Effects.arc(at, parts, r, heights[at % parts], NOTHING, 0.6f)).gone();
        }
    }

    /** A circle that closes in on its middle. When it's there, the attack lands. */
    public void closing(@NotNull Location center, double radius, int ticks, @NotNull Look look) {
        int parts = parts(radius);
        float[] heights = heights(center, radius, parts);
        for (int i = 0; i < parts; i++) {
            fx.sign(center, look, Effects.arc(i, parts, (float) radius, heights[i] + 0.03f, 0.1f, 1.03f))
                    .to(Math.max(1, ticks - 1), Effects.arc(i, parts, 0.1f, OVER_GROUND + 0.03f, 0.05f, 1.03f))
                    .gone();
        }
    }

    /** Half as many in a crowd. The circle is still clear to see then. */
    private int parts(double radius) {
        return fx.stage.isCrowded() ? Math.clamp(Math.round(radius * 1.3), 5, 13) : Math.clamp(Math.round(radius * 2.6), 8, 26);
    }

    private int step() {
        return fx.stage.isCrowded() ? STEP * 2 : STEP;
    }

    private static float @NotNull [] heights(@NotNull Location center, double radius, int parts) {
        float[] heights = new float[parts];
        for (int i = 0; i < parts; i++) {
            double angle = Math.PI * 2 * (i + 0.5) / parts;
            heights[i] = height(center, Math.cos(angle) * radius, Math.sin(angle) * radius);
        }
        return heights;
    }

    /** A line along these points, which are on the ground already. */
    public void line(@NotNull List<Location> points, int ticks, float wide, @NotNull Look look) {
        List<Vector3f> corners = corners(points);
        for (int i = 1; i < corners.size(); i++) {
            Vector3f from = corners.get(i - 1), to = corners.get(i);
            fx.sign(points.getFirst(), look, Pose.bar(from, to, NOTHING, NOTHING))
                    .to(3, Pose.bar(from, to, wide, 0.06f))
                    .rest(Math.max(0, ticks - 6))
                    .to(3, Pose.bar(from, to, NOTHING, NOTHING))
                    .gone();
        }
    }

    /** Only the points where the way turns, seen from the first one. So a straight line is one piece. */
    private static @NotNull List<Vector3f> corners(@NotNull List<Location> points) {
        List<Vector3f> corners = new ArrayList<>();
        Vector3f last = null, way = null;
        for (Location point : points) {
            Vector3f here = Pose.vector(point.toVector().subtract(points.getFirst().toVector())).add(0, OVER_GROUND, 0);
            if (last == null) {
                corners.add(here);
            } else {
                Vector3f next = new Vector3f(here).sub(last);
                if (next.lengthSquared() < 1e-6f) continue;
                next.normalize();
                if (way != null && way.dot(next) < 0.999f) corners.add(last);
                way = next;
            }
            last = here;
        }
        if (last != null && last != corners.getLast()) corners.add(last);
        return corners;
    }

    /**
     * Arrows that run along these points, to show where something is going to come from.
     *
     * @param apart so many points between two arrows
     */
    public void arrows(@NotNull List<Location> points, int apart, int ticks, float wide, @NotNull Look look) {
        Location start = points.getFirst();
        int step = Math.min(step(), Math.max(2, ticks)); // they run at least once
        for (int i = 0; i + apart < points.size(); i += apart) {
            Vector3f here = Pose.vector(points.get(i).toVector().subtract(start.toVector())).add(0, OVER_GROUND, 0);
            Vector3f next = Pose.vector(points.get(i + apart).toVector().subtract(start.toVector())).add(0, OVER_GROUND, 0);
            Vector3f way = new Vector3f(next).sub(here).setComponent(1, 0);
            if (way.lengthSquared() < 1e-6f) continue;
            way.normalize();
            for (int side = -1; side <= 1; side += 2) {
                Piece half = fx.sign(start, look, arrow(here, way, side, wide));
                for (int left = ticks; left >= step; left -= step) half.to(step - 1, arrow(next, way, side, wide)).to(0, arrow(here, way, side, wide));
                half.gone();
            }
        }
    }

    /** One half of an arrow head with its tip at this point. */
    private static @NotNull Transformation arrow(@NotNull Vector3f tip, @NotNull Vector3f way, int side, float wide) {
        Vector3f across = new Vector3f(-way.z, 0, way.x).mul(side);
        Vector3f end = new Vector3f(tip).add(new Vector3f(across).mul(wide / 2)).sub(new Vector3f(way).mul(wide * 0.4f));
        return Pose.bar(tip, end, 0.14f, 0.05f);
    }

    /** A bright spot that grows on the ground until the attack lands. */
    public void spot(@NotNull Location ground, float size, int ticks, @NotNull Look look) {
        Quaternionf turn = Pose.turned();
        fx.sign(ground, look, Pose.standing(0, 0, 0, NOTHING, 0.04f, NOTHING, turn))
                .to(Math.max(1, ticks - 2), Pose.standing(0, 0, 0, size, 0.05f, size, Pose.spinY(1.5f).mul(turn)))
                .gone();
    }
}
