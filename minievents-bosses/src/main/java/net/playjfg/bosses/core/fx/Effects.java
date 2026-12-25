package net.playjfg.bosses.core.fx;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Effects made of flying blocks and items, which are all gone by themselves after a moment. What the ground does is in
 * {@link GroundFx}. Call on the thread that owns the place.
 */
public final class Effects {

    private static final float FULL = (float) (Math.PI * 2);
    private static final float NOTHING = 0.005f;

    final Stage stage;

    public Effects(@NotNull Stage stage) {
        this.stage = stage;
    }

    // ---- One piece ----

    /** Only for show. It isn't there if effects are off or there are too many already. */
    public @NotNull Piece piece(@NotNull Location at, @NotNull Look look, @NotNull Transformation pose) {
        if (!stage.visuals().enabled || stage.spawnedCount() >= stage.mostPieces()) return Piece.NONE;
        return sign(at, look, pose);
    }

    /** Only for show too, but it stays for a while and would be missed, like the moon. There's always room for it. */
    public @NotNull Piece lasting(@NotNull Location at, @NotNull Look look, @NotNull Transformation pose) {
        return stage.visuals().enabled ? sign(at, look, pose) : Piece.NONE;
    }

    /** Something players have to see, like where an attack is going to land. It's always there. */
    public @NotNull Piece sign(@NotNull Location at, @NotNull Look look, @NotNull Transformation pose) {
        Location straight = at.clone(); // it would turn with the spot
        straight.setYaw(0);
        straight.setPitch(0);
        Display display = look.item() != null
                ? stage.spawnTracked(straight, ItemDisplay.class, item -> {
                    item.setItemStack(look.item());
                    prepare(item, look, pose);
                })
                : stage.spawnTracked(straight, BlockDisplay.class, block -> {
                    block.setBlock(look.block() == null ? Material.STONE.createBlockData() : look.block());
                    prepare(block, look, pose);
                });
        return display == null ? Piece.NONE : new Piece(stage, display);
    }

    private static void prepare(@NotNull Display display, @NotNull Look look, @NotNull Transformation pose) {
        display.setTransformation(pose);
        if (look.bright()) display.setBrightness(new Display.Brightness(15, 15));
    }

    /** So many of them, after debris-percent and a bit less in a crowd. */
    int scaled(int count) {
        return Math.round(count * stage.piecesPercent() / 100f);
    }

    /** For shapes that would fall apart with fewer than {@code least}, and don't need more than {@code count}. */
    int scaled(int count, int least) {
        return Math.clamp(scaled(count), Math.min(least, count), count);
    }

    /** Between two numbers. */
    static float some(double least, double most) {
        return (float) (least + ThreadLocalRandom.current().nextDouble() * (most - least));
    }

    /** A block or an item, this large in every direction. */
    static @NotNull Transformation cube(@NotNull Look look, @NotNull Vector3f at, float size, @NotNull Quaternionf turn) {
        return look.item() != null ? Pose.item(at.x, at.y, at.z, size, turn) : Pose.block(at.x, at.y, at.z, size, size, size, turn);
    }

    // ---- Things that fly ----

    /** Chunks burst out of a point, fall down and stay on the ground for a moment. */
    public void burst(@NotNull Location at, int count, double spread, @NotNull Look... looks) {
        burst(at, count, spread, spread * 0.6, looks);
    }

    /** @param height how far up they fly */
    public void burst(@NotNull Location at, int count, double spread, double height, @NotNull Look... looks) {
        Location ground = Ground.at(at, 0, 10);
        float floor = ground == null ? -1 : (float) (ground.getY() - at.getY());
        for (int i = scaled(count); i > 0; i--) {
            Look look = Look.any(looks);
            float angle = some(0, FULL), far = some(0.3, 1) * (float) spread, up = some(0.35, 1) * (float) height, size = some(0.14, 0.42);
            Vector3f end = new Vector3f((float) Math.cos(angle) * far, floor + size * 0.4f, (float) Math.sin(angle) * far);
            Quaternionf turn = Pose.tumbled(), spin = Pose.spin(1.9f);
            Piece piece = piece(at, look, cube(look, new Vector3f(), size * 0.6f, turn));
            for (int step = 1; step <= 3; step++) {
                float t = step / 3f;
                Vector3f there = new Vector3f(end).mul(t);
                there.y = end.y * t * t + 4 * up * t * (1 - t);
                turn = new Quaternionf(spin).mul(turn);
                piece.to(4, cube(look, there, size, turn));
            }
            piece.rest((int) some(4, 18)).to(6, cube(look, new Vector3f(end).sub(0, size * 0.8f, 0), size * 0.5f, turn)).gone();
        }
    }

    /**
     * A cloud of cubes that swell up, drift apart and vanish.
     *
     * @param wide how far they are from the middle
     */
    public void puff(@NotNull Location at, int count, double wide, float size, @NotNull Look... looks) {
        for (int i = scaled(count); i > 0; i--) {
            Look look = Look.any(looks);
            Vector3f there = direction(1).mul(some(0.3, 1) * (float) wide);
            there.y = Math.abs(there.y) * 0.6f;
            Quaternionf turn = Pose.tumbled();
            float large = size * some(0.6, 1.2);
            piece(at, look, cube(look, new Vector3f(there).mul(0.3f), large * 0.2f, turn))
                    .to(4, cube(look, there, large, turn))
                    .to((int) some(6, 12), cube(look, new Vector3f(there).mul(1.5f).add(0, 0.5f, 0), NOTHING, Pose.spin(1.2f).mul(turn)))
                    .gone();
        }
    }

    /** Thin splinters that shoot straight out to all sides. */
    public void sparks(@NotNull Location at, int count, double reach, @NotNull Look... looks) {
        for (int i = scaled(count); i > 0; i--) {
            Look look = Look.any(looks);
            Vector3f way = direction(0.6f);
            Quaternionf turn = Pose.along(way);
            float far = some(0.5, 1) * (float) reach, wide = some(0.04, 0.09);
            piece(at, look, bar(way, 0.2f, 0.1f, wide, turn))
                    .to(3, bar(way, far * 0.7f, far * 0.35f, wide, turn))
                    .to(4, bar(way, far, NOTHING, NOTHING, turn))
                    .gone();
        }
    }

    private static @NotNull Transformation bar(@NotNull Vector3f way, float far, float length, float wide, @NotNull Quaternionf turn) {
        return Pose.block(way.x * far, way.y * far, way.z * far, length, wide, wide, turn);
    }

    /** One piece flies from here to there and gets smaller on its way. */
    public void fly(@NotNull Location from, @NotNull Location to, int ticks, float size, @NotNull Look look) {
        Vector3f way = Pose.vector(to.toVector().subtract(from.toVector()));
        Quaternionf turn = Pose.tumbled();
        piece(from, look, cube(look, new Vector3f(), size, turn))
                .to(ticks, cube(look, way, size * 0.3f, Pose.spin(2.5f).mul(turn)))
                .gone();
    }

    /** A flash: a few cubes blow up and are gone at once. */
    public void flash(@NotNull Location at, float size, @NotNull Look... looks) {
        for (Look look : looks) {
            Quaternionf turn = Pose.tumbled();
            piece(at, look, cube(look, new Vector3f(), size * 0.2f, turn))
                    .to(2, cube(look, new Vector3f(), size, Pose.spin(0.5f).mul(turn)))
                    .to(4, cube(look, new Vector3f(), NOTHING, Pose.spin(1.2f).mul(turn)))
                    .gone();
        }
    }

    /**
     * The way a blade took through the air.
     *
     * @param at     the middle of the one who strikes
     * @param facing where to
     * @param tilt   0 = flat, in radians
     * @param turned from the left to the right instead
     */
    public void slash(@NotNull Location at, @NotNull Vector facing, double reach, double tilt, boolean turned, @NotNull Look look) {
        int parts = scaled(9, 5);
        float open = (float) Math.toRadians(150), step = open / parts, radius = (float) reach;
        Vector3f front = Pose.vector(facing).setComponent(1, 0);
        if (front.lengthSquared() < 1e-6f) return;
        front.normalize();
        Vector3f side = new Vector3f(front).cross(0, 1, 0).mul((float) Math.cos(tilt)).add(0, (float) Math.sin(tilt), 0);
        for (int i = 0; i < parts; i++) {
            float angle = (turned ? -1 : 1) * (open / 2 - step * (i + 0.5f));
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle), full = (float) Math.sin(Math.PI * (i + 0.7f) / (parts + 0.4f));
            Vector3f out = new Vector3f(front).mul(cos).add(new Vector3f(side).mul(sin)), along = new Vector3f(side).mul(cos).sub(new Vector3f(front).mul(sin));
            Quaternionf turn = Pose.axes(along.normalize(), out.normalize());
            float length = radius * step * 1.15f, wide = radius * 0.3f * full;
            piece(at, look, blade(out, radius * 0.85f, NOTHING, NOTHING, turn))
                    .rest(i * 3 / parts)
                    .to(1, blade(out, radius, length, wide, turn))
                    .to(5, blade(out, radius * 1.12f, length, NOTHING, turn))
                    .gone();
        }
    }

    private static @NotNull Transformation blade(@NotNull Vector3f out, float far, float length, float wide, @NotNull Quaternionf turn) {
        return Pose.block(out.x * far, out.y * far, out.z * far, length, 0.04f, wide, turn);
    }

    /** A beam of light shoots up into the sky, then gets thinner until it's gone. */
    public void beam(@NotNull Location at, float height, float wide, int ticks, @NotNull Look... looks) {
        float size = wide;
        for (Look look : looks) {
            Quaternionf turn = Pose.turned();
            float now = size;
            piece(at, look, Pose.standing(0, 0, 0, now * 0.3f, 0.1f, now * 0.3f, turn))
                    .to(4, Pose.standing(0, 0, 0, now, height, now, turn))
                    .to(ticks, Pose.standing(0, 0, 0, NOTHING, height, NOTHING, Pose.spinY(1.5f).mul(turn)))
                    .gone();
            size *= 0.5f; // the next one is inside of this one
        }
    }

    // ---- Rings ----

    /** A flat ring runs outwards, as from a roar. */
    public void ring(@NotNull Location center, double from, double to, int ticks, float wide, @NotNull Look look) {
        int parts = scaled(Math.clamp(Math.round(to * 2.6), 10, 30), 10);
        float first = (float) from, last = (float) to;
        for (int i = 0; i < parts; i++) {
            piece(center, look, arc(i, parts, first, 0.1f, wide, 1.03f))
                    .to(Math.max(1, ticks * 2 / 3), arc(i, parts, first + (last - first) * 0.75f, 0.1f, wide, 1.03f))
                    .to(Math.max(1, ticks / 3), arc(i, parts, last, 0.1f, NOTHING, 1.03f))
                    .gone();
        }
    }

    /** One of so many parts of a ring that lies flat. */
    static @NotNull Transformation arc(float part, int parts, float radius, float height, float wide, float full) {
        float angle = FULL * (part + 0.5f) / parts, cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        float length = Math.max(NOTHING, 2 * radius * (float) Math.tan(Math.PI / parts) * full);
        return Pose.block(cos * radius, height, sin * radius, length, 0.05f, wide, Pose.along(new Vector3f(-sin, 0, cos)));
    }

    /** Somewhere to the side or up. 0 = only up, 1 = all directions alike. */
    private static @NotNull Vector3f direction(float flat) {
        float angle = some(0, FULL), up = some(-flat * 0.4, 1), side = (float) Math.sqrt(Math.max(0, 1 - up * up));
        return new Vector3f((float) Math.cos(angle) * side, up, (float) Math.sin(angle) * side);
    }
}
