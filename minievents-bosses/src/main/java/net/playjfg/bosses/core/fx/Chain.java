package net.playjfg.bosses.core.fx;

import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A chain or a rope between two points that both move. Call update() every tick or two, and remove() when done. */
public final class Chain {

    private final Stage stage;
    private final Location origin;
    private final float thick;
    private final List<Display> links = new ArrayList<>();

    public Chain(@NotNull Effects fx, @NotNull Location at, int count, float thick, @NotNull Look look) {
        this.stage = fx.stage;
        this.origin = at.clone();
        this.thick = thick;
        for (int i = 0; i < count; i++) {
            Display link = fx.lasting(at, look, Pose.block(0, 0, 0, 0, 0, 0, new Quaternionf())).display();
            if (link != null) links.add(link);
        }
    }

    public void update(@NotNull Location from, @NotNull Location to, int smoothTicks) {
        if (!from.getWorld().equals(origin.getWorld()) || !to.getWorld().equals(origin.getWorld())) return;
        Vector3f first = Pose.vector(from.toVector().subtract(origin.toVector())), last = Pose.vector(to.toVector().subtract(origin.toVector()));
        float sag = first.distance(last) * 0.06f;
        Vector3f here = first;
        for (int i = 0; i < links.size(); i++) {
            float t = (i + 1f) / links.size();
            Vector3f next = new Vector3f(first).lerp(last, t).sub(0, sag * 4 * t * (1 - t), 0);
            Piece.animate(links.get(i), smoothTicks, link(here, next));
            here = next;
        }
    }

    private @NotNull Transformation link(@NotNull Vector3f from, @NotNull Vector3f to) {
        Vector3f way = new Vector3f(to).sub(from);
        float length = way.length();
        Quaternionf turn = length < 1e-4f ? new Quaternionf() : new Quaternionf().rotationTo(new Vector3f(0, 1, 0), way);
        return Pose.standing(from.x, from.y, from.z, thick, length * 1.03f, thick, turn);
    }

    public void remove() {
        for (Display link : links) stage.removeLater(link, 0);
        links.clear();
    }
}
