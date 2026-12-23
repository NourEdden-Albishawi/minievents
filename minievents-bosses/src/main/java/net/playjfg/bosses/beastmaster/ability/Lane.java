package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Fx;
import org.bukkit.Location;
import org.bukkit.Particle;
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
        Location at = Fx.ground(middle, 4, 6);
        if (at == null) return null;
        Vector back = direction.clone().setY(0).normalize().multiply(-1);
        int steps = 0;
        for (; steps < Math.clamp(length / 2, 1, 24); steps++) {
            Location before = Fx.ground(at.clone().add(back), 0, 2); // one block down at most: it has to run up here again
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
            Location next = Fx.ground(at.clone().add(this.direction), 0, 4);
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

    /** Marks both edges and the end in red. */
    void draw() {
        Vector edge = side.clone().multiply(width / 2);
        for (Location middle : path) {
            for (int s = -1; s <= 1; s += 2) dot(middle, edge.clone().multiply(s));
        }
        Location end = path.getLast();
        for (double d = -width / 2 + 0.5; d < width / 2; d += 0.5) dot(end, side.clone().multiply(d));
    }

    /** A dotted line down the middle. */
    void drawMiddle(@NotNull Particle.DustOptions dust) {
        for (Location at : path) at.getWorld().spawnParticle(Particle.DUST, at.clone().add(0, 0.2, 0), 2, 0.1, 0, 0.1, 0, dust);
    }

    private static void dot(@NotNull Location middle, @NotNull Vector offset) {
        Location at = middle.clone().add(offset);
        Location ground = Fx.ground(at, 1, 2);
        if (ground == null) ground = at;
        at.getWorld().spawnParticle(Particle.DUST, ground.add(0, 0.15, 0), 1, 0, 0, 0, 0, Fx.BLOOD);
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
