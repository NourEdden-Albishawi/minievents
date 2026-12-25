package net.playjfg.bosses.core.fx;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What the ground around a boss does: it shakes, cracks, freezes, and pieces of it fly up. All of it is copies made of
 * displays, the world itself is never changed. Call on the thread that owns the place.
 */
public final class GroundFx {

    private static final float NOTHING = 0.005f;
    /** How far the ground may go up or down from where an effect starts. */
    private static final int UP = 2, DOWN = 3;

    private final Effects fx;

    public GroundFx(@NotNull Effects fx) {
        this.fx = fx;
    }

    /** A block of the ground, seen from the middle of the effect. */
    private record Spot(@NotNull Block block, float x, float y, float z, float distance) {}

    /**
     * Some of the ground between two distances, picked at random.
     *
     * @param most  not more blocks than this
     * @param plain only full blocks. Chests, signs and other things like that would look strange when they fly around.
     */
    private static @NotNull List<Spot> around(@NotNull Location center, double from, double to, int most, boolean plain) {
        if (most <= 0) return List.of();
        // Which columns there are is only a bit of counting. Finding the ground takes longer, so that's done for as few as possible.
        int reach = (int) Math.ceil(to), side = 2 * reach + 1, left = 0;
        double west = center.getBlockX() - reach + 0.5 - center.getX(), north = center.getBlockZ() - reach + 0.5 - center.getZ();
        int[] columns = new int[side * side];
        for (int i = 0; i < columns.length; i++) {
            double x = west + i / side, z = north + i % side, distance = x * x + z * z;
            if (distance >= from * from && distance <= to * to) columns[left++] = i;
        }

        List<Spot> spots = new ArrayList<>(Math.min(most, left));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // Not every column has ground that can be used, but where hardly any has, it isn't worth it to look at all of them.
        for (int tries = Math.min(left, most * 4 + 8); tries > 0 && spots.size() < most; tries--) {
            int pick = random.nextInt(left), column = columns[pick];
            columns[pick] = columns[--left]; // never the same one twice
            float x = (float) (west + column / side), z = (float) (north + column % side);
            Block block = Ground.block(center.clone().add(x, 0, z), UP, DOWN);
            if (block == null || plain && !block.getType().isOccluding()) continue;
            spots.add(new Spot(block, x, (float) (block.getBoundingBox().getMaxY() - center.getY()), z, (float) Math.hypot(x, z)));
        }
        return spots;
    }

    // ---- The ground itself ----

    /**
     * The ground jumps up, one ring after the other.
     *
     * @param speed blocks per tick
     * @param most  not more blocks than this
     */
    public void wave(@NotNull Location center, double from, double to, double speed, double height, int most) {
        for (Spot spot : around(center, from, to, fx.scaled(most), true)) {
            hop(center, spot, (int) ((spot.distance - from) / Math.max(0.05, speed)), Effects.some(0.6, 1) * (float) height, 0.35f);
        }
    }

    /** The ground trembles here for a moment. */
    public void shake(@NotNull Location center, double radius, double height, int most) {
        for (Spot spot : around(center, 0, radius, fx.scaled(most), true)) {
            hop(center, spot, (int) Effects.some(0, 4), Effects.some(0.4, 1) * (float) height, 0.12f);
        }
    }

    private void hop(@NotNull Location center, @NotNull Spot spot, int after, float height, float tilt) {
        Quaternionf flat = new Quaternionf(), turn = new Quaternionf().rotationXYZ(Effects.some(-tilt, tilt), 0, Effects.some(-tilt, tilt));
        fx.piece(center, Look.of(spot.block.getBlockData()), Pose.block(spot.x, spot.y - 0.5f, spot.z, 0.97f, 0.97f, 0.97f, flat))
                .rest(after)
                .to(3, Pose.block(spot.x, spot.y - 0.5f + height, spot.z, 0.98f, 0.98f, 0.98f, turn))
                .to(4, Pose.block(spot.x, spot.y - 0.5f, spot.z, 0.97f, 0.97f, 0.97f, flat))
                .gone();
    }

    /**
     * Something runs along under the ground: it jumps up at one point after the other.
     *
     * @param every ticks from one point to the next
     */
    public void run(@NotNull List<Location> points, double every, double height) {
        for (int i = 0; i < points.size(); i++) {
            Location at = points.get(i);
            for (Spot spot : around(at, 0, 1.1, 2, true)) hop(at, spot, (int) (i * every), Effects.some(0.6, 1) * (float) height, 0.4f);
        }
    }

    /** Pieces of the ground come loose, float in the air for a while and crash down again. */
    public void rocks(@NotNull Location center, double from, double to, int count, double height, int stay) {
        for (Spot spot : around(center, from, to, fx.scaled(count), true)) {
            Look look = Look.of(spot.block.getBlockData());
            float size = Effects.some(0.45, 0.85), top = spot.y + Effects.some(0.6, 1) * (float) height;
            Quaternionf turn = Pose.spin(0.8f), more = Pose.spin(1.3f).mul(turn);
            Piece rock = fx.piece(center, look, Pose.block(spot.x, spot.y - 0.5f, spot.z, size, size, size, new Quaternionf()))
                    .rest((int) Effects.some(0, 8))
                    .to(12, Pose.block(spot.x, top, spot.z, size, size, size, turn));
            for (int floated = 0; floated < stay; floated += 14) {
                turn = more;
                more = Pose.spin(0.5f).mul(turn);
                rock.to(14, Pose.block(spot.x, top + Effects.some(-0.25, 0.25), spot.z, size, size, size, turn));
            }
            Location landing = center.clone().add(spot.x, spot.y + 0.1, spot.z);
            rock.to(4, Pose.block(spot.x, spot.y, spot.z, size, size, size, more))
                    .then(() -> fx.burst(landing, 3, 1.1, look))
                    .to(5, Pose.block(spot.x, spot.y - size, spot.z, size, size, size, more))
                    .gone();
        }
    }

    // ---- Over the ground ----

    /**
     * Jagged cracks run outwards from the middle, stay for a moment and close again.
     *
     * @param core shines inside of the cracks, or null for nothing
     */
    public void cracks(@NotNull Location center, int count, double length, int stay, @NotNull Look edge, @Nullable Look core) {
        int parts = Math.max(2, (int) Math.round(length / 1.3)), cracks = fx.scaled(count, 3);
        float each = (float) length / parts, start = Effects.some(0, Math.PI * 2);
        for (int i = 0; i < cracks; i++) {
            float angle = start + (float) (Math.PI * 2 / cracks) * i + Effects.some(-0.25, 0.25);
            Vector3f from = new Vector3f((float) Math.cos(angle) * 0.3f, 0, (float) Math.sin(angle) * 0.3f);
            for (int part = 0; part < parts; part++) {
                angle += Effects.some(-0.55, 0.55);
                Vector3f to = new Vector3f(from).add((float) Math.cos(angle) * each, 0, (float) Math.sin(angle) * each);
                Location ground = Ground.at(center.clone().add(to.x, 0, to.z), 1, 2);
                if (ground == null) break;
                to.y = (float) (ground.getY() - center.getY());
                float wide = 0.3f * (1 - (float) part / parts) + 0.07f;
                line(center, from, to, wide, 0.03f, part * 2, stay, edge);
                if (core != null) line(center, from, to, wide * 0.45f, 0.05f, part * 2 + 1, stay, core);
                from = to;
            }
        }
    }

    /** Grows from one point to the other. */
    private void line(@NotNull Location center, @NotNull Vector3f from, @NotNull Vector3f to, float wide, float high, int after, int stay, @NotNull Look look) {
        Vector3f way = new Vector3f(to).sub(from), little = new Vector3f(from).add(new Vector3f(way).mul(0.02f));
        Vector3f past = new Vector3f(way).normalize(wide * 0.3f).add(to); // so the corners are closed
        fx.piece(center, look, Pose.bar(from, little, NOTHING, NOTHING))
                .rest(after)
                .to(2, Pose.bar(from, past, wide, high * 2))
                .rest(Math.max(1, stay - after))
                .to(8, Pose.bar(from, past, NOTHING, NOTHING))
                .gone();
    }

    /**
     * Something spreads over the ground, like frost or blood, and draws back later.
     *
     * @param most not more blocks than this
     */
    public void cover(@NotNull Location center, double radius, int stay, int most, @NotNull Look... looks) {
        for (Spot spot : around(center, 0, radius, fx.scaled(most), false)) {
            // Thinner towards the edge, so it isn't a perfect circle.
            float size = Math.min(1.01f, Effects.some(0.75, 1.3) * (1.25f - 0.6f * spot.distance / (float) Math.max(1, radius)));
            plate(center, spot.x, spot.y, spot.z, size, (int) (spot.distance * 1.6), stay + (int) Effects.some(0, 12), Look.any(looks));
        }
    }

    /** One thin plate on the ground, like a footprint. */
    public void plate(@NotNull Location ground, float size, int stay, @NotNull Look look) {
        plate(ground, 0, 0, 0, size, 0, stay, look);
    }

    private void plate(@NotNull Location center, float x, float y, float z, float size, int after, int stay, @NotNull Look look) {
        float high = Effects.some(0.03, 0.09);
        Quaternionf turn = Pose.spinY((float) (Math.PI / 2) * ThreadLocalRandom.current().nextInt(4)), none = new Quaternionf(turn);
        fx.piece(center, look, Pose.standing(x, y - 0.02f, z, NOTHING, NOTHING, NOTHING, none))
                .rest(after)
                .to(4, Pose.standing(x, y - 0.02f, z, size, high, size, turn))
                .rest(stay)
                .to(10, Pose.standing(x, y - 0.02f, z, NOTHING, NOTHING, NOTHING, none))
                .gone();
    }

    // ---- Out of the ground ----

    /**
     * A spike that shoots out of the ground, stays for a moment and sinks back.
     *
     * @param tilt how crooked it stands, in radians
     */
    public void spike(@NotNull Location ground, float height, float width, double tilt, int after, int stay, @NotNull Look... looks) {
        Quaternionf turn = new Quaternionf().rotationXYZ(Effects.some(-tilt, tilt), Effects.some(0, Math.PI), Effects.some(-tilt, tilt));
        int parts = height > 1.4 ? 3 : 2;
        for (int i = 0; i < parts; i++) {
            float bottom = height * 0.4f * i, high = height * (i == parts - 1 ? 1 - 0.4f * i : 0.46f), wide = width * (1 - 0.68f * i / (parts - 1));
            Look look = Look.any(looks);
            fx.piece(ground, look, tier(turn, bottom - height * 1.15f, high, wide))
                    .rest(after)
                    .to(3, tier(turn, bottom, high, wide))
                    .rest(stay)
                    .to(8, tier(turn, bottom - height * 1.15f, high, wide))
                    .gone();
        }
    }

    private static @NotNull org.bukkit.util.Transformation tier(@NotNull Quaternionf turn, float up, float high, float wide) {
        Vector3f at = turn.transform(new Vector3f(0, up - 0.1f, 0));
        return Pose.standing(at.x, at.y, at.z, wide, high, wide, turn);
    }

    /** Spikes here and there around a point. The closest ones come first. */
    public void spikes(@NotNull Location center, double from, double to, int count, double height, int stay, @NotNull Look... looks) {
        for (Spot spot : around(center, from, to, fx.scaled(count), false)) {
            Location ground = center.clone().add(spot.x + Effects.some(-0.3, 0.3), spot.y, spot.z + Effects.some(-0.3, 0.3));
            spike(ground, Effects.some(0.5, 1) * (float) height, 0.25f + 0.15f * (float) height, 0.35, (int) (spot.distance * 1.2), stay, looks);
        }
    }

    // ---- Out of the sky ----

    /** Thin drops or flakes fall all over the place for a moment. */
    public void rain(@NotNull Location center, double radius, int count, int during, float wide, float length, int fall, @NotNull Look... looks) {
        for (Spot spot : around(center, 0, radius, fx.scaled(count), false)) {
            float top = spot.y + Effects.some(7, 11), x = spot.x + Effects.some(-0.5, 0.5), z = spot.z + Effects.some(-0.5, 0.5);
            Quaternionf turn = Pose.turned();
            fx.piece(center, Look.any(looks), Pose.standing(x, top, z, NOTHING, NOTHING, NOTHING, turn))
                    .rest((int) Effects.some(0, during))
                    .to(fall, Pose.standing(x, spot.y, z, wide, length, wide, turn))
                    .to(3, Pose.standing(x, spot.y, z, wide * 3, 0.03f, wide * 3, turn))
                    .to(3, Pose.standing(x, spot.y, z, NOTHING, NOTHING, NOTHING, turn))
                    .gone();
        }
    }
}
