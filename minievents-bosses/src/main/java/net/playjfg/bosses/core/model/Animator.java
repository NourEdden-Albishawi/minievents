package net.playjfg.bosses.core.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * Decides how a model stands right now: idle or walking, with at most one action (an attack, a stun...) on top.
 * Bones an action doesn't use keep walking, and every change is blended so nothing snaps.
 * No server classes here: the pack's preview tool uses this too.
 */
public final class Animator {

    private static final float BLEND_TICKS = 5;
    /** Quick hits would be over before they blended in. */
    private static final float FAST_BLEND_TICKS = 2;
    private static final int FAST_CLIP_TICKS = 20;
    /** "ride_stun" is played instead of "stun" in the saddle. */
    private static final String RIDE = "ride_";

    private final Rig rig;
    private final int head;
    private final int torso;
    private final @Nullable Rig.Clip idle;
    private final @Nullable Rig.Clip walk;
    private final @Nullable Rig.Clip ride;

    private final Rig.Pose from;
    private final Rig.Pose shown;
    private final Rig.Pose target;
    private final Rig.Pose moving;
    private final Rig.Pose world;

    private boolean riding;
    private float clock;
    private float stepPhase;
    private int steps;
    private float walking;
    private float lookYaw, lookPitch;
    private float blend = 1;
    private float blendTicks = BLEND_TICKS;

    private @Nullable String actionName;
    private @Nullable Rig.Clip action;
    private float actionTime;
    private float actionHit;

    /** A clip that goes on by itself, like the shell pose, while a short one plays over it. */
    private record Held(@NotNull String name, @NotNull Rig.Clip clip, float time, float hit) {}

    private @Nullable Held held;

    public Animator(@NotNull Rig rig) {
        this.rig = rig;
        this.head = rig.index("head");
        this.torso = rig.index("torso");
        this.idle = rig.clip("idle");
        this.walk = rig.clip("walk");
        this.ride = rig.clip("ride");
        int bones = rig.bones().size();
        this.from = new Rig.Pose(bones);
        this.shown = new Rig.Pose(bones);
        this.target = new Rig.Pose(bones);
        this.moving = new Rig.Pose(bones);
        this.world = new Rig.Pose(bones);
    }

    /**
     * Starts an action. Unknown names do nothing.
     *
     * @param hitTicks when the attack lands, so the wind-up matches its setting. 0 = as drawn.
     */
    public void play(@NotNull String name, int hitTicks) {
        if (riding && rig.clip(RIDE + name) != null) name = RIDE + name;
        Rig.Clip clip = rig.clip(name);
        if (clip == null) return;
        if (clip.mode != Rig.Mode.ONCE) held = null;
        else if (action != null && actionName != null && action.mode != Rig.Mode.ONCE) held = new Held(actionName, action, actionTime, actionHit);
        actionName = name;
        action = clip;
        actionTime = 0;
        actionHit = hitTicks > 0 && clip.hit > 0 ? hitTicks : clip.hit;
        startBlend();
        if (clip.mode == Rig.Mode.ONCE && clip.ticks < FAST_CLIP_TICKS) blendTicks = FAST_BLEND_TICKS;
    }

    boolean isRiding() {
        return riding;
    }

    /** What the last step returned. */
    @NotNull Rig.Pose pose() {
        return world;
    }

    /** How often one of its feet came down so far. */
    int steps() {
        return steps;
    }

    /** In the saddle the "ride" clip replaces standing and walking, if the model has one. */
    public void setRiding(boolean riding) {
        if (this.riding == riding || ride == null) return;
        this.riding = riding;
        String current = actionName;
        if (!riding && current != null && current.startsWith(RIDE)) play(current.substring(RIDE.length()), 0); // fell off meanwhile
        startBlend();
    }

    /** Ends this action if it's the one running. */
    public void stop(@NotNull String name) {
        if (held != null && (held.name.equals(name) || held.name.equals(RIDE + name))) held = null;
        if (!name.equals(actionName) && !(RIDE + name).equals(actionName)) return;
        actionName = null;
        action = null;
        startBlend();
    }

    private void startBlend() {
        from.set(shown);
        blend = 0;
        blendTicks = BLEND_TICKS;
    }

    /**
     * Moves on by some ticks.
     *
     * @param moved how far it walked meanwhile, in blocks at scale 1
     * @param yaw   where the head should look, in degrees left (+) or right (-) of the body
     * @param pitch up (+) or down (-)
     * @return every bone's place, in pixels from the feet. Reused by the next call.
     */
    public @NotNull Rig.Pose step(float ticks, float moved, float yaw, float pitch) {
        clock += ticks;
        float before = stepPhase;
        stepPhase = (stepPhase + moved / rig.stride()) % 1;
        // Twice in every loop of the walk clip, a leg is all the way in front.
        if (!riding && moved > 0 && (before < 0.5f) != (stepPhase < 0.5f)) steps++;
        float wanted = Math.clamp(moved / Math.max(0.01f, ticks) / 0.06f, 0, 1);
        walking += (wanted - walking) * Math.min(1, ticks * 0.2f);
        lookYaw += (yaw - lookYaw) * Math.min(1, ticks * 0.25f);
        lookPitch += (pitch - lookPitch) * Math.min(1, ticks * 0.25f);
        blend = Math.min(1, blend + ticks / blendTicks);
        if (action != null) {
            actionTime += ticks;
            if (action.mode == Rig.Mode.ONCE && time(action) >= action.ticks) {
                Held back = held;
                held = null;
                action = back == null ? null : back.clip;
                actionName = back == null ? null : back.name;
                actionTime = back == null ? 0 : back.time;
                actionHit = back == null ? 0 : back.hit;
                startBlend();
            }
        }

        target.reset();
        moving.reset();
        Rig.Clip still = riding ? ride : idle;
        if (still != null) rig.sample(still, clock % still.ticks, target);
        if (walk != null && !riding) {
            rig.sample(walk, stepPhase * walk.ticks, moving);
            target.blend(moving, walking);
        }
        Rig.Clip current = action;
        if (head >= 0 && (current == null || !current.uses(head)) && (held == null || !held.clip.uses(head))) {
            target.turn[head].premul(new Quaternionf().rotationYXZ(riding ? 0 : (float) Math.toRadians(lookYaw), (float) Math.toRadians(lookPitch), 0));
        }
        // What the short clip doesn't move stays as it was, like the axes that are still flying.
        if (held != null) sample(held.clip, time(held.clip, held.time, held.hit));
        if (current != null) sample(current, time(current));
        // The beast decides where they go, so a rider turns his whole upper body to aim.
        if (riding && torso >= 0) target.turn[torso].premul(new Quaternionf().rotationY((float) Math.toRadians(lookYaw)));

        shown.set(from);
        shown.blend(target, blend * blend * (3 - 2 * blend));
        rig.resolve(shown, world);
        return world;
    }

    private void sample(@NotNull Rig.Clip clip, float time) {
        rig.sample(clip, clip.mode == Rig.Mode.LOOP ? time % clip.ticks : Math.min(time, clip.ticks), target);
    }

    private float time(@NotNull Rig.Clip clip) {
        return time(clip, actionTime, actionHit);
    }

    /** The clip's own time: the part before the hit is stretched to fit the attack's wind-up. */
    private static float time(@NotNull Rig.Clip clip, float passed, float hit) {
        if (clip.hit <= 0 || hit <= 0) return passed;
        return passed < hit ? passed * clip.hit / hit : clip.hit + passed - hit;
    }
}
