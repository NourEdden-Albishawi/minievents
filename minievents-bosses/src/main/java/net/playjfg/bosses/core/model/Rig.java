package net.playjfg.bosses.core.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A boss model's skeleton, shape and animations, read from models/&lt;id&gt;.rig. The resource pack is made from the
 * same file, so the two always match. No server classes here: the pack's preview tool uses this too.
 *
 * Units are pixels (16 = 1 block), y is up, the model faces -z and its right hand is at +x. Angles are in degrees.
 * <pre>
 * stride 4                         blocks walked in one loop of the "walk" clip, at scale 1
 * bone name parent x y z           the point it turns around. A r_ bone also makes its mirrored l_ bone.
 * cube bone material x y z w h d   what it looks like, and what can be hit. Mirrored like the bone.
 * clip name ticks loop|once|hold [hit]    hit = the tick where the attack lands
 * bone tick r x y z | p x y z | s size    keys of that clip. b_ = both sides, mirrored.
 * </pre>
 */
public final class Rig {

    public record Bone(@NotNull String name, int parent, @NotNull Vector3f pivot) {}

    public enum Mode { LOOP, ONCE, HOLD }

    private record Key(float tick, float x, float y, float z) {}

    /** Keys per bone, or null where the clip leaves a bone alone. */
    public static final class Clip {
        final Mode mode;
        final float ticks;
        final float hit;
        private final List<Key>[] turn;
        private final List<Key>[] move;
        private final List<Key>[] size;

        @SuppressWarnings("unchecked")
        private Clip(float ticks, Mode mode, float hit, int bones) {
            this.ticks = ticks;
            this.mode = mode;
            this.hit = hit;
            this.turn = new List[bones];
            this.move = new List[bones];
            this.size = new List[bones];
        }

        public float length() {
            return ticks;
        }

        boolean uses(int bone) {
            return turn[bone] != null || move[bone] != null || size[bone] != null;
        }
    }

    /** Where every bone is. Turned and moved relative to its parent, or already added up by {@link #resolve}. */
    public static final class Pose {
        public final Quaternionf[] turn;
        public final Vector3f[] at;
        public final float[] size;
        /** For the maths in between, so posing every bone several times a second makes no garbage. */
        private final Vector3f scratch = new Vector3f();

        public Pose(int bones) {
            turn = new Quaternionf[bones];
            at = new Vector3f[bones];
            size = new float[bones];
            for (int i = 0; i < bones; i++) {
                turn[i] = new Quaternionf();
                at[i] = new Vector3f();
                size[i] = 1;
            }
        }

        void reset() {
            for (int i = 0; i < size.length; i++) {
                turn[i].identity();
                at[i].zero();
                size[i] = 1;
            }
        }

        void set(@NotNull Pose other) {
            for (int i = 0; i < size.length; i++) {
                turn[i].set(other.turn[i]);
                at[i].set(other.at[i]);
                size[i] = other.size[i];
            }
        }

        /** Moves this pose towards the other one. 1 = all the way. */
        void blend(@NotNull Pose other, float amount) {
            for (int i = 0; i < size.length; i++) {
                turn[i].slerp(other.turn[i], amount);
                at[i].lerp(other.at[i], amount);
                size[i] += (other.size[i] - size[i]) * amount;
            }
        }
    }

    private final List<Bone> bones = new ArrayList<>();
    /** Every bone's cubes, seen from the point it turns around. In the order of the bones. */
    private final List<Shape> shapes = new ArrayList<>();
    private final Map<String, Clip> clips = new HashMap<>();
    private float stride = 4;
    private List<String> attacks = List.of();

    private Rig() {}

    public @NotNull List<Bone> bones() {
        return bones;
    }

    public @Nullable Clip clip(@NotNull String name) {
        return clips.get(name);
    }

    public @NotNull List<String> clipNames() {
        return clips.keySet().stream().sorted().toList();
    }

    /** The clips for normal hits: "attack", and "attack_b" and so on if it has several. */
    public @NotNull List<String> attacks() {
        return attacks;
    }

    public float stride() {
        return stride;
    }

    public int index(@NotNull String bone) {
        for (int i = 0; i < bones.size(); i++) {
            if (bones.get(i).name.equals(bone)) return i;
        }
        return -1;
    }

    // ---- Posing ----

    /** Writes the clip's pose at this tick. Bones it doesn't use stay as they are. */
    void sample(@NotNull Clip clip, float tick, @NotNull Pose into) {
        for (int i = 0; i < bones.size(); i++) {
            if (!clip.uses(i)) continue;
            Vector3f angles = value(clip.turn[i], tick, 0, into.scratch);
            into.turn[i].rotationYXZ((float) Math.toRadians(angles.y), (float) Math.toRadians(angles.x), (float) Math.toRadians(angles.z));
            value(clip.move[i], tick, 0, into.at[i]);
            // A clip that says nothing about the size doesn't bring back a weapon that another one put away.
            if (clip.size[i] != null) into.size[i] = value(clip.size[i], tick, 1, into.scratch).x;
        }
    }

    /** Writes the value at this tick into {@code out} and returns it. */
    private static @NotNull Vector3f value(@Nullable List<Key> keys, float tick, float none, @NotNull Vector3f out) {
        if (keys == null) return out.set(none);
        Key before = keys.getFirst();
        for (Key key : keys) {
            if (key.tick >= tick) {
                float span = key.tick - before.tick;
                float t = span <= 0 ? 1 : Math.clamp((tick - before.tick) / span, 0, 1);
                t = t * t * (3 - 2 * t); // eases in and out of every key
                return out.set(before.x + (key.x - before.x) * t, before.y + (key.y - before.y) * t, before.z + (key.z - before.z) * t);
            }
            before = key;
        }
        return out.set(before.x, before.y, before.z);
    }

    /** Adds every bone up with its parents: from here on, positions are pixels from the model's feet. */
    void resolve(@NotNull Pose local, @NotNull Pose world) {
        for (int i = 0; i < bones.size(); i++) {
            Bone bone = bones.get(i);
            Vector3f offset = world.scratch.set(bone.pivot).add(local.at[i]);
            if (bone.parent < 0) {
                world.at[i].set(offset);
                world.turn[i].set(local.turn[i]);
                world.size[i] = local.size[i];
                continue;
            }
            int parent = bone.parent; // always earlier in the list
            offset.sub(bones.get(parent).pivot).mul(world.size[parent]).rotate(world.turn[parent]);
            world.at[i].set(world.at[parent]).add(offset);
            world.turn[i].set(world.turn[parent]).mul(local.turn[i]);
            world.size[i] = world.size[parent] * local.size[i];
        }
    }

    // ---- Hitting ----

    /**
     * Where a line first touches the model in this pose, see {@link Shape#hit}.
     *
     * @param pose   from {@link Animator#step}. Everything is in pixels from the model's feet.
     * @param margin how far around every part still counts
     */
    float hit(@NotNull Pose pose, @NotNull Vector3f from, @NotNull Vector3f way, float most, float margin) {
        Vector3f start = new Vector3f(), step = new Vector3f();
        float closest = Shape.MISS;
        for (int i = 0; i < bones.size(); i++) {
            Shape shape = shapes.get(i);
            float size = pose.size[i];
            if (size < 0.05f || shape.isEmpty()) continue; // put away, like a weapon that was thrown
            // Twice the margin, because a corner moves out in all three directions.
            if (!Shape.passes(pose.at[i], shape.radius() * size + margin * 2, from, way, most)) continue;
            // Turning the line the other way is less work than turning every cube.
            pose.turn[i].transformInverse(start.set(from).sub(pose.at[i])).div(size);
            pose.turn[i].transformInverse(step.set(way)).div(size);
            closest = Math.min(closest, shape.hit(start, step, Math.min(most, closest), margin / size));
        }
        return closest;
    }

    /** How far the model reaches from its feet in this pose, in pixels. */
    float radius(@NotNull Pose pose) {
        float radius = 0;
        for (int i = 0; i < bones.size(); i++) {
            if (!shapes.get(i).isEmpty()) radius = Math.max(radius, pose.at[i].length() + shapes.get(i).radius() * pose.size[i]);
        }
        return radius;
    }

    // ---- Reading ----

    public static @NotNull Rig read(@NotNull Reader source) throws IOException {
        Rig rig = new Rig();
        Clip clip = null;
        BufferedReader reader = new BufferedReader(source);
        String line;
        int number = 0;
        while ((line = reader.readLine()) != null) {
            number++;
            int comment = line.indexOf('#');
            if (comment >= 0) line = line.substring(0, comment);
            if (line.isBlank()) continue;
            String[] words = line.trim().split("\\s+");
            try {
                switch (words[0]) {
                    case "cube" -> rig.addCube(words);
                    case "stride" -> rig.stride = number(words[1]);
                    case "bone" -> rig.addBone(words);
                    case "clip" -> {
                        clip = new Clip(number(words[2]), Mode.valueOf(words[3].toUpperCase(java.util.Locale.ROOT)),
                                words.length > 4 ? number(words[4]) : 0, rig.bones.size());
                        rig.clips.put(words[1], clip);
                    }
                    default -> {
                        if (clip == null) throw new IllegalArgumentException("key outside a clip");
                        if (words[0].startsWith("b_")) {
                            rig.addKeys(clip, "r_" + words[0].substring(2), words, false);
                            rig.addKeys(clip, "l_" + words[0].substring(2), words, true);
                        } else {
                            rig.addKeys(clip, words[0], words, false);
                        }
                    }
                }
            } catch (RuntimeException ex) {
                throw new IOException("line " + number + ": " + ex.getMessage(), ex);
            }
        }
        rig.attacks = rig.clipNames().stream().filter(name -> name.matches("attack(_[b-z])?")).toList();
        return rig;
    }

    private void addBone(@NotNull String[] words) {
        Vector3f pivot = new Vector3f(number(words[3]), number(words[4]), number(words[5]));
        bones.add(new Bone(words[1], parent(words[2]), pivot));
        shapes.add(new Shape());
        if (!words[1].startsWith("r_")) return;
        String parent = words[2].startsWith("r_") ? "l_" + words[2].substring(2) : words[2];
        bones.add(new Bone("l_" + words[1].substring(2), parent(parent), new Vector3f(-pivot.x, pivot.y, pivot.z)));
        shapes.add(new Shape());
    }

    private void addCube(@NotNull String[] words) {
        float x = number(words[3]), y = number(words[4]), z = number(words[5]);
        float width = number(words[6]), height = number(words[7]), depth = number(words[8]);
        addCube(words[1], x, y, z, width, height, depth);
        if (words[1].startsWith("r_")) addCube("l_" + words[1].substring(2), -x - width, y, z, width, height, depth);
    }

    private void addCube(@NotNull String name, float x, float y, float z, float width, float height, float depth) {
        int bone = parent(name);
        Vector3f pivot = bones.get(bone).pivot;
        shapes.get(bone).box(x - pivot.x, y - pivot.y, z - pivot.z, width, height, depth);
    }

    private int parent(@NotNull String name) {
        if (name.equals("-")) return -1;
        int parent = index(name);
        if (parent < 0) throw new IllegalArgumentException("unknown bone " + name);
        return parent;
    }

    private void addKeys(@NotNull Clip clip, @NotNull String name, @NotNull String[] words, boolean mirrored) {
        int bone = parent(name);
        float tick = number(words[1]);
        int flip = mirrored ? -1 : 1;
        for (int i = 2; i < words.length; ) {
            switch (words[i]) {
                case "r" -> {
                    keys(clip.turn, bone).add(new Key(tick, number(words[i + 1]), flip * number(words[i + 2]), flip * number(words[i + 3])));
                    i += 4;
                }
                case "p" -> {
                    keys(clip.move, bone).add(new Key(tick, flip * number(words[i + 1]), number(words[i + 2]), number(words[i + 3])));
                    i += 4;
                }
                case "s" -> {
                    float size = number(words[i + 1]);
                    keys(clip.size, bone).add(new Key(tick, size, size, size));
                    i += 2;
                }
                default -> throw new IllegalArgumentException("unknown key " + words[i] + " in " + Arrays.toString(words));
            }
        }
    }

    private static @NotNull List<Key> keys(@NotNull List<Key>[] tracks, int bone) {
        if (tracks[bone] == null) tracks[bone] = new ArrayList<>();
        return tracks[bone];
    }

    private static float number(@NotNull String word) {
        return Float.parseFloat(word);
    }
}
