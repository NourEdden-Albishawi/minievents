package net.playjfg.bosses.core.fx;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A ring of blocks or items that circles something that moves, like the boss. Call update() every tick or two on
 * the boss's thread, and remove() when done.
 */
public final class Orbit {

    /** So far from where the pieces are, there are new ones. Farther away, some players' games wouldn't draw them. */
    private static final double MAX_AWAY = 16;

    private final Stage stage;
    private final Effects fx;
    private final Look look;
    private final List<Display> pieces = new ArrayList<>();
    private final float wide, high, deep;
    private final boolean sign;
    /** Where the pieces are. They stay there, their poses say how far away from it they show. So there's only one thing to send for each. */
    private Location origin;
    private Consumer<List<Display>> setUp = all -> {};

    /** @param deep a small number makes flat plates that face outwards. Items are only as large as they are high. */
    public Orbit(@NotNull Effects fx, @NotNull Location at, @NotNull Look look, int count, float wide, float high, float deep) {
        this(fx, at, look, count, wide, high, deep, false);
    }

    private Orbit(@NotNull Effects fx, @NotNull Location at, @NotNull Look look, int count, float wide, float high, float deep, boolean sign) {
        this.stage = fx.stage;
        this.fx = fx;
        this.look = look;
        this.wide = wide;
        this.high = high;
        this.deep = deep;
        this.sign = sign;
        this.origin = straight(at);
        for (int i = 0; i < count; i++) add(Pose.block(0, 0, 0, 0, 0, 0, new Quaternionf()));
    }

    private void add(@NotNull Transformation pose) {
        Display piece = (sign ? fx.sign(origin, look, pose) : fx.lasting(origin, look, pose)).display();
        if (piece != null) pieces.add(piece);
    }

    /** Does this with all pieces, and again whenever there are new ones. */
    public void setUp(@NotNull Consumer<List<Display>> setUp) {
        this.setUp = setUp;
        setUp.accept(pieces());
    }

    /** A dashed circle on the ground, for an attack that moves along with the boss. Players have to see it, so it's always there. */
    public static @NotNull Orbit circle(@NotNull Effects fx, @NotNull Location at, double radius, @NotNull Look look) {
        int parts = Math.clamp(Math.round(radius * 2.6), 8, 26);
        return new Orbit(fx, at, look, parts, (float) (Math.PI * 2 * radius / parts * 0.6), 0.05f, 0.16f, true);
    }

    /**
     * @param center      where the ring is centered (it follows this point)
     * @param angle       rotation of the whole ring, in radians
     * @param radius      distance of each piece from the center
     * @param height      how far above center the ring sits
     * @param smoothTicks how long the movement to this pose takes
     */
    public void update(@NotNull Location center, double angle, double radius, double height, int smoothTicks) {
        List<Display> old = List.of();
        if ((!center.getWorld().equals(origin.getWorld()) || center.distanceSquared(origin) > MAX_AWAY * MAX_AWAY) && Bukkit.isOwnedByCurrentRegion(center)) {
            origin = straight(center);
            old = pieces();
            pieces.clear();
        }
        Vector3f middle = Pose.vector(center.toVector().subtract(origin.toVector())).add(0, (float) height, 0);
        int count = old.isEmpty() ? pieces.size() : old.size();
        for (int i = 0; i < count; i++) {
            double around = angle + Math.PI * 2 / count * i;
            float x = middle.x + (float) (Math.sin(around) * radius), z = middle.z + (float) (Math.cos(around) * radius);
            Quaternionf turn = new Quaternionf().rotationY((float) around);
            Transformation pose = look.item() != null ? Pose.item(x, middle.y, z, high, turn) : Pose.block(x, middle.y, z, wide, high, deep, turn);
            if (old.isEmpty()) Piece.animate(pieces.get(i), smoothTicks, pose);
            else add(pose);
        }
        if (old.isEmpty()) return;
        // Players' games apply a new place and a new pose at different times, so moved pieces would show somewhere else for
        // a moment. New ones are where they should be at once. The old ones stay until everyone sees the new ones.
        for (Display piece : old) stage.removeLater(piece, 2);
        setUp.accept(pieces());
    }

    private static @NotNull Location straight(@NotNull Location at) {
        return new Location(at.getWorld(), at.getX(), at.getY(), at.getZ());
    }

    public @NotNull List<Display> pieces() {
        return List.copyOf(pieces);
    }

    public void remove() {
        for (Display piece : pieces) stage.removeLater(piece, 0);
        pieces.clear();
    }
}
