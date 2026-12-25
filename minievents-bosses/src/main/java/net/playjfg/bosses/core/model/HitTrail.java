package net.playjfg.bosses.core.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Where a boss or minion has been during the last moments, for finding out whether a line hits it. Everyone sees it a
 * little late, so what a player clicks on is where it was, not where it is. Only for the mob's own thread.
 */
final class HitTrail {

    /** One for every other tick, so this goes back a bit more than a second. */
    private static final int LENGTH = 12;

    private static final class Moment {
        int time = Integer.MIN_VALUE;
        double x, y, z;
        float yaw;
        boolean visible;
        /** How its 3D model stood, and how far that reached, or null while there was none. */
        @Nullable Rig.Pose pose;
        float radius;
        boolean posed;
    }

    /** The normal mob's boxes, or null if they aren't known. */
    private final @Nullable Shape mob;
    private final Rig rig;
    /** How many blocks a pixel is. */
    private final float unit;
    private final Moment[] past = new Moment[LENGTH];
    private int next;

    HitTrail(@NotNull Rig rig, @Nullable Shape mob, float scale) {
        this.rig = rig;
        this.mob = mob;
        this.unit = Math.max(0.01f, scale) / 16;
        for (int i = 0; i < LENGTH; i++) past[i] = new Moment();
    }

    /**
     * Remembers where it is now.
     *
     * @param time any number that goes up by one every tick
     * @param yaw  where its body faces
     * @param pose how its 3D model stands, or null if there is none right now. It's copied.
     */
    void add(int time, double x, double y, double z, float yaw, boolean visible, @Nullable Rig.Pose pose) {
        Moment moment = past[next];
        next = (next + 1) % LENGTH;
        moment.time = time;
        moment.x = x;
        moment.y = y;
        moment.z = z;
        moment.yaw = yaw;
        moment.visible = visible;
        moment.posed = pose != null;
        if (pose == null) return;
        if (moment.pose == null) moment.pose = new Rig.Pose(rig.bones().size());
        moment.pose.set(pose);
        moment.radius = rig.radius(pose);
    }

    /**
     * How far along a line it was hit, or infinity if it wasn't. All in blocks.
     *
     * @param time   when. The two moments around it both count, because nobody knows exactly what a player saw.
     * @param model  true = its 3D model, false = the normal mob
     * @param dx     where the line goes, one block long
     * @param most   how far
     * @param margin how far around it still counts
     */
    double hit(int time, boolean model, double x, double y, double z, double dx, double dy, double dz, double most, double margin) {
        Moment before = null, after = null;
        for (Moment moment : past) {
            if (moment.time == Integer.MIN_VALUE) continue;
            if (moment.time <= time) {
                if (before == null || moment.time > before.time) before = moment;
            } else if (after == null || moment.time < after.time) {
                after = moment;
            }
        }
        double closest = Double.POSITIVE_INFINITY;
        if (before != null) closest = hit(before, model, x, y, z, dx, dy, dz, most, margin);
        if (after != null) closest = Math.min(closest, hit(after, model, x, y, z, dx, dy, dz, most, margin));
        return closest;
    }

    private double hit(@NotNull Moment moment, boolean model, double x, double y, double z,
                       double dx, double dy, double dz, double most, double margin) {
        Rig.Pose pose = moment.pose;
        if (!moment.visible || (model ? !moment.posed || pose == null : mob == null)) return Double.POSITIVE_INFINITY;
        x -= moment.x;
        y -= moment.y;
        z -= moment.z;
        float radius = model ? moment.radius : mob.radius();
        double far = radius * unit + margin * 2 + most;
        if (x * x + y * y + z * z > far * far) return Double.POSITIVE_INFINITY; // nearly always

        // Into the model's own space: pixels from its feet, front -z. A mob at yaw 0 looks towards +z.
        double yaw = Math.toRadians(moment.yaw), cos = Math.cos(yaw), sin = Math.sin(yaw);
        Vector3f from = new Vector3f((float) (-x * cos - z * sin), (float) y, (float) (x * sin - z * cos)).div(unit);
        Vector3f way = new Vector3f((float) (-dx * cos - dz * sin), (float) dy, (float) (dx * sin - dz * cos)).div(unit);
        float around = (float) margin / unit;
        return model ? rig.hit(pose, from, way, (float) most, around) : mob.hit(from, way, (float) most, around);
    }
}
