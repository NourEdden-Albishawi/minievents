package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A straight strip on the ground that something is about to run along. */
final class Lane {

    private final Location start;
    private final Vector direction;
    private final Vector side;
    private final double width;
    /** The middle of the strip, one point per block, on the ground. */
    private final List<Location> path = new ArrayList<>();

    /** For the boss itself. Ends early at a wall, a deep drop or the edge of the boss's area. */
    Lane(@NotNull BossFight fight, @NotNull Location start, @NotNull Vector direction, double length, double width) {
        this(start, direction, length, width, fight);
    }

    /**
     * A strip that passes through a spot, half of its length on each side. It starts and ends early at walls and
     * deep drops, but isn't limited to the boss's area. Null if there's no ground at that spot.
     */
    static @Nullable Lane through(@NotNull Location middle, @NotNull Vector direction, double length, double width) {
        Location at = Ground.at(middle, 4, 6);
        if (at == null) return null;
        Vector back = direction.clone().setY(0).normalize().multiply(-1);
        int steps = 0;
        for (; steps < Math.clamp(length / 2, 1, 24); steps++) {
            Location before = Ground.at(at.clone().add(back), 0, 2); // one block down at most: it has to run up here again
            if (before == null) break;
            at = before;
        }
        return new Lane(at, direction, steps + length / 2, width, null);
    }

    private Lane(@NotNull Location start, @NotNull Vector direction, double length, double width, @Nullable BossFight leash) {
        this.start = start.clone();
        this.direction = direction.clone().setY(0).normalize();
        this.side = new Vector(-this.direction.getZ(), 0, this.direction.getX());
        this.width = Math.max(1, width);

        Location at = this.start.clone();
        path.add(at);
        for (int i = 1; i <= Math.clamp(length, 1, 48); i++) {
            Location next = Ground.at(at.clone().add(this.direction), 0, 4);
            if (next == null || leash != null && leaves(leash, at, next)) break;
            path.add(next);
            at = next;
        }
    }

    /** Going back towards the middle is fine, even from outside. */
    private static boolean leaves(@NotNull BossFight fight, @NotNull Location from, @NotNull Location to) {
        Location middle = fight.getAnchorLocation();
        return !BossMoves.inLeash(fight, to) && to.distanceSquared(middle) >= from.distanceSquared(middle);
    }

    @NotNull Location start() { return start.clone(); }

    @NotNull Vector direction() { return direction.clone(); }

    int length() { return path.size() - 1; }

    /** Marks both edges and the end of it for so many ticks, with arrows that run down the middle. */
    void draw(@NotNull BossFight fight, int ticks, @NotNull Look look) {
        List<Location> left = edge(-1), right = edge(1);
        fight.marks().line(left, ticks, 0.18f, look);
        fight.marks().line(right, ticks, 0.18f, look);
        fight.marks().line(List.of(left.getLast(), right.getLast()), ticks, 0.18f, look);
        fight.marks().arrows(path, Math.clamp(length() / 5, 2, 6), ticks, (float) Math.min(2, width * 0.55), look);
    }

    /** One of its edges, a bit inside, so two strips side by side can be told apart. */
    private @NotNull List<Location> edge(int which) {
        Vector offset = side.clone().multiply(which * (width / 2 - 0.12));
        List<Location> edge = new ArrayList<>(path.size());
        for (Location middle : path) {
            Location at = middle.clone().add(offset), ground = Ground.at(at, 1, 2);
            if (ground != null) at.setY(ground.getY());
            edge.add(at);
        }
        return edge;
    }

    /** How far along the strip a spot is, from its start. */
    double along(@NotNull Location at) {
        return from(at).dot(direction);
    }

    /** How far left (negative) or right of the middle a spot is. */
    double across(@NotNull Location at) {
        return from(at).dot(side);
    }

    boolean covers(@NotNull Player player) {
        return Math.abs(across(player.getLocation())) <= width / 2;
    }

    /** Sideways, away from the middle of the strip. */
    @NotNull Vector outwards(@NotNull Player player) {
        return side.clone().multiply(across(player.getLocation()) < 0 ? -1 : 1);
    }

    private @NotNull Vector from(@NotNull Location at) {
        return at.toVector().subtract(start.toVector()).setY(0);
    }
}
