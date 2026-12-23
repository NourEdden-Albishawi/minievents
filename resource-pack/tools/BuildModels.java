import net.playjfg.bosses.core.model.Animator;
import net.playjfg.bosses.core.model.Rig;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Makes the resource pack's boss models and textures from the plugin's models/<id>.rig files.
 * Needs the plugin's classes and JOML on the classpath. Run from the resource-pack folder, after DrawItems:
 *   java -cp <classes>;<joml> tools/BuildModels.java <vanilla items folder> [preview folder [ids to draw]]
 */
public class BuildModels {

    static final int DETAIL = 2; // texture pixels per model pixel
    static final Path RIGS = Path.of("../minievents-bosses/src/main/resources/models");
    static final Path ASSETS = Path.of("pack", "assets");

    /** Boss id, and the color of its glowing parts. The plugin changes that color when it gets angry. */
    static final Map<String, Integer> BOSSES = new TreeMap<>(Map.ofEntries(
            Map.entry("titan", 0x4FE3FF),
            Map.entry("fighter_slave", 0xFFA63D),
            Map.entry("titan_reactor", 0x4FE3FF),
            Map.entry("frost_warden", 0x7FE9FF),
            Map.entry("frozen_guard", 0x7FE9FF),
            Map.entry("blood_reaver", 0xD8261C),
            Map.entry("blood_thrall", 0xD8261C),
            Map.entry("beastmaster", 0x8CFF5A),
            Map.entry("war_beast", 0xFFB52E),
            Map.entry("war_wolf", 0xFFB52E)));

    static final Map<String, int[]> RAMPS = Map.ofEntries(
            Map.entry("ice", new int[]{0x3f78a8, 0x69a8d4, 0x8cc6e8, 0xaeddf5, 0xe6f8ff}),
            Map.entry("steel", new int[]{0x1f2a3d, 0x33445e, 0x475d7c, 0x5f789a, 0x93abc8}),
            Map.entry("cloth", new int[]{0x15233f, 0x203459, 0x2b4573, 0x38568a, 0x5577ab}),
            Map.entry("flesh", new int[]{0x6e3b3b, 0xa85f5c, 0xc97b74, 0xdd958b, 0xf0b8ab}),
            Map.entry("rot", new int[]{0x2b3826, 0x445538, 0x576a46, 0x6b7f57, 0x8d9f76}),
            Map.entry("crimson", new int[]{0x2e0508, 0x5a0c12, 0x7d141b, 0xa01f26, 0xcf4040}),
            Map.entry("nether", new int[]{0x17141a, 0x2a252d, 0x3b343e, 0x4d4551, 0x71667a}),
            Map.entry("leather", new int[]{0x2c1a0f, 0x4a2e1b, 0x624027, 0x7b5434, 0xa67a50}),
            Map.entry("wood", new int[]{0x2b1d12, 0x4c3521, 0x644830, 0x7d5d40, 0xa5825d}),
            Map.entry("hide", new int[]{0x2b2a2c, 0x464346, 0x5a5659, 0x6f6a6c, 0x938c8d}),
            Map.entry("fur", new int[]{0x2a211c, 0x45372e, 0x5a493d, 0x705d4f, 0x968172}),
            Map.entry("skin", new int[]{0x5c6263, 0x848c8c, 0x9ba3a2, 0xb1b8b5, 0xd0d5d1}),
            Map.entry("green", new int[]{0x16301f, 0x244a2f, 0x32623f, 0x417a50, 0x66a277}),
            Map.entry("iron", new int[]{0x2a2e33, 0x474d54, 0x5f676f, 0x79828b, 0xa2acb5}),
            Map.entry("rust", new int[]{0x2f1c14, 0x57311f, 0x78472b, 0x945e39, 0xbf8656}),
            Map.entry("plate", new int[]{0x4a5560, 0x76838f, 0x93a1ad, 0xafbdc8, 0xd9e6f0}),
            Map.entry("dark", new int[]{0x171b21, 0x272e36, 0x343d47, 0x434e5a, 0x61707e}),
            Map.entry("gold", new int[]{0x4d3410, 0x7d5a1e, 0xa67c2c, 0xc79b42, 0xecca78}),
            Map.entry("bone", new int[]{0x5a5140, 0x9d9276, 0xc2b797, 0xddd3b7, 0xf6f0dc}));

    /** Corners in model pixels, relative to the bone's pivot. */
    record Cube(String bone, String material, float[] from, float[] to, Map<String, int[]> uv) {
        float size(int axis) { return to[axis] - from[axis]; }
    }

    static final List<String> FACES = List.of("north", "south", "east", "west", "up", "down");

    public static void main(String[] args) throws Exception {
        for (Map.Entry<String, Integer> boss : BOSSES.entrySet()) {
            if (args.length > 2 && !args[2].contains(boss.getKey())) continue; // only redraw these
            String id = boss.getKey(), text = Files.readString(RIGS.resolve(id + ".rig"));
            Rig rig = Rig.read(new StringReader(text));
            List<Cube> cubes = cubes(rig, text);
            BufferedImage texture = paint(cubes, id);
            write(ASSETS.resolve("jfg/textures/item/boss/" + id + ".png"), texture);
            for (Rig.Bone bone : rig.bones()) {
                Files.createDirectories(ASSETS.resolve("jfg/models/boss/" + id));
                Files.createDirectories(ASSETS.resolve("jfg/items/boss/" + id));
                Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/" + bone.name() + ".json"), model(cubes, bone.name(), id, texture.getWidth()));
                Files.writeString(ASSETS.resolve("jfg/items/boss/" + id + "/" + bone.name() + ".json"), "{\"model\": " + item(id, bone.name(), boss.getValue()) + "}\n");
            }
            if (id.equals("blood_reaver")) Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/" + THROWN_AXE + ".json"), model(flying(cubes), THROWN_AXE, id, texture.getWidth()));
            if (id.equals("titan_reactor")) Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/item.json"), inHand(model(whole(rig, cubes), "item", id, texture.getWidth())));
            System.out.println(id + ": " + rig.bones().size() + " parts, " + cubes.size() + " cubes, " + texture.getWidth() + "px texture, clips " + rig.clipNames());
            if (args.length > 1) Preview.make(rig, cubes, texture, boss.getValue(), new File(args[1]), id);
        }
        // Thrown weapons are tagged like the items, so only players with the pack see the model.
        thrown(args[0], "armor_stand", "titan_stand", "titan_reactor", "item");
        thrown(args[0], "anvil", "titan_anchor", "titan", "anchor");
        thrown(args[0], "netherite_axe", "reaver_axe", "blood_reaver", THROWN_AXE);
        if (args.length > 1) Preview.pair(new File(args[1], "beastmaster-ride.png"));
    }

    static final String THROWN_AXE = "thrown_axe";

    static void thrown(String vanillaItems, String item, String tag, String id, String bone) throws Exception {
        String vanilla = Files.readString(Path.of(vanillaItems, item + ".json")).strip();
        int start = vanilla.indexOf('{', vanilla.indexOf("\"model\""));
        Files.writeString(ASSETS.resolve("minecraft/items/" + item + ".json"), "{\"model\": {\"type\": \"minecraft:condition\", \"property\": \"minecraft:component\", "
                + "\"predicate\": \"minecraft:custom_data\", \"value\": {\"PublicBukkitValues\": {\"jfg:item_id\": \"" + tag + "\"}},\n\"on_true\": "
                + item(id, bone, BOSSES.get(id)) + ",\n\"on_false\": " + vanilla.substring(start, vanilla.lastIndexOf('}')).strip() + "}}\n");
    }

    /**
     * The plugin turns a flying axe over (90 degrees around x), because a normal item stands upright and has to lie flat.
     * So this one is built the other way: blade along x, handle along y, and it lies flat afterwards. Spins around its middle.
     */
    static List<Cube> flying(List<Cube> cubes) {
        List<Cube> turned = new ArrayList<>();
        for (Cube c : cubes) {
            if (!c.bone.equals("r_axe")) continue;
            float[] from = {c.from[1], c.from[2] + 5, c.from[0]}, to = {c.to[1], c.to[2] + 5, c.to[0]};
            Map<String, int[]> uv = new HashMap<>();
            uv.put("east", c.uv.get("up"));
            uv.put("west", c.uv.get("down"));
            uv.put("up", sideways(c.uv.get("south")));
            uv.put("down", sideways(c.uv.get("north")));
            uv.put("south", sideways(c.uv.get("east")));
            uv.put("north", sideways(c.uv.get("west")));
            turned.add(new Cube(THROWN_AXE, c.material, from, to, uv));
        }
        return turned;
    }

    /** The reactor as an item: empty, without a Coolant Cell, and all in one piece. */
    static List<Cube> whole(Rig rig, List<Cube> cubes) {
        List<Cube> all = new ArrayList<>();
        for (Cube c : cubes) {
            if (c.bone.startsWith("lights") || c.bone.equals("cell")) continue;
            Vector3f move = new Vector3f(rig.bones().get(rig.index(c.bone)).pivot()).sub(0, 15.5f, 0);
            float[] from = {c.from[0] + move.x, c.from[1] + move.y, c.from[2] + move.z}, to = {c.to[0] + move.x, c.to[1] + move.y, c.to[2] + move.z};
            all.add(new Cube("item", c.material, from, to, c.uv));
        }
        return all;
    }

    static String inHand(String model) {
        String hand = "{\"rotation\": [0, 160, 0], \"translation\": [0, 3, 1], \"scale\": [0.35, 0.35, 0.35]}";
        return model.replaceFirst("\\{", "{\"gui_light\": \"side\", \"display\": {"
                + "\"gui\": {\"rotation\": [18, 205, 0], \"scale\": [0.48, 0.48, 0.48]}, "
                + "\"ground\": {\"translation\": [0, 3, 0], \"scale\": [0.35, 0.35, 0.35]}, "
                + "\"fixed\": {\"scale\": [0.5, 0.5, 0.5]}, "
                + "\"thirdperson_righthand\": " + hand + ", \"thirdperson_lefthand\": " + hand + ", "
                + "\"firstperson_righthand\": " + hand + ", \"firstperson_lefthand\": " + hand + "}, ");
    }

    static int[] sideways(int[] uv) {
        return new int[]{uv[0], uv[1], uv[2], uv[3], 90};
    }

    static String item(String id, String bone, int glow) {
        return "{\"type\": \"minecraft:model\", \"model\": \"jfg:boss/" + id + "/" + bone + "\", \"tints\": ["
                + "{\"type\": \"minecraft:custom_model_data\", \"index\": 0, \"default\": 16777215}, "
                + "{\"type\": \"minecraft:custom_model_data\", \"index\": 1, \"default\": " + glow + "}]}";
    }

    static List<Cube> cubes(Rig rig, String text) {
        List<Cube> cubes = new ArrayList<>();
        for (String line : text.split("\n")) {
            String[] w = line.replaceAll("#.*", "").trim().split("\\s+");
            if (!w[0].equals("cube")) continue;
            float[] n = new float[6];
            for (int i = 0; i < 6; i++) n[i] = Float.parseFloat(w[i + 3]);
            cubes.add(cube(rig, w[1], w[2], n[0], n));
            if (w[1].startsWith("r_")) cubes.add(cube(rig, "l_" + w[1].substring(2), w[2], -n[0] - n[3], n));
        }
        return cubes;
    }

    static Cube cube(Rig rig, String bone, String material, float x, float[] n) {
        int index = rig.index(bone);
        if (index < 0 || !material.equals("glow") && !RAMPS.containsKey(material)) throw new IllegalStateException(bone + " " + material);
        Vector3f pivot = rig.bones().get(index).pivot();
        float[] from = {x - pivot.x, n[1] - pivot.y, n[2] - pivot.z};
        float[] to = {from[0] + n[3], from[1] + n[4], from[2] + n[5]};
        for (int i = 0; i < 3; i++) if (from[i] < -24 || to[i] > 24) throw new IllegalStateException(bone + " cube is too far from its pivot: " + Arrays.toString(n));
        return new Cube(bone, material, from, to, new HashMap<>());
    }

    // ---- Texture ----

    static BufferedImage paint(List<Cube> cubes, String id) {
        record Area(Cube cube, String face, int w, int h) {}
        List<Area> areas = new ArrayList<>();
        for (Cube cube : cubes) for (String face : FACES) {
            boolean side = face.equals("east") || face.equals("west"), flat = face.equals("up") || face.equals("down");
            areas.add(new Area(cube, face, pixels(cube.size(side ? 2 : 0)), pixels(cube.size(flat ? 2 : 1))));
        }
        areas.sort(Comparator.comparingInt((Area a) -> -a.h));
        for (int size = 128; ; size *= 2) {
            int x = 0, y = 0, row = 0;
            boolean fits = true;
            for (Area a : areas) {
                if (x + a.w > size) { x = 0; y += row; row = 0; }
                if (y + a.h > size) { fits = false; break; }
                a.cube.uv.put(a.face, new int[]{x, y, a.w, a.h});
                x += a.w;
                row = Math.max(row, a.h);
            }
            if (!fits) continue;
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Random random = new Random(id.hashCode());
            for (Area a : areas) face(image, a.cube, a.face, random);
            return image;
        }
    }

    static int pixels(float length) {
        return Math.max(1, Math.round(length * DETAIL));
    }

    static void face(BufferedImage image, Cube cube, String face, Random random) {
        int[] uv = cube.uv.get(face);
        int w = uv[2], h = uv[3];
        boolean plate = (cube.material.equals("plate") || cube.material.equals("iron")), big = w >= 14 && h >= 14;
        int[][] shade = new int[w][h];
        int seed = random.nextInt(1000);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int s = noise(x / 2, y / 2, seed) < 0.4 ? 2 : 3;               // soft 2-pixel patches
            if (noise(x, y, seed + 7) < 0.08) s--;                          // specks
            if (y > h * 0.75 && noise(x, y, seed + 3) < 0.55) s = Math.min(s, 2); // darker towards the bottom
            if (cube.material.equals("dark") && h >= 10 && y % 5 == 4) s = 1;     // ribs
            if (plate && big) {                                             // an inset panel with rivets
                int edge = Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y));
                if (edge == 3) s = 1;
                if (edge == 4 && (x == 4 || y == 4)) s = 4;
                if ((x == 1 || x == w - 2) && (y == 1 || y == h - 2)) s = 0;
            }
            if (w > 3 && h > 3) {
                if (y == 0 || x == 0) s = 4;
                if (y == h - 1 || x == w - 1) s = 1;
            }
            shade[x][y] = s;
        }
        if (plate && big) {
            for (int scratch = 0; scratch < 2; scratch++) {
                int x = 5 + random.nextInt(w - 9), y = 5 + random.nextInt(h - 9), length = 3 + random.nextInt(4);
                for (int i = 0; i < length && x + i < w - 5 && y + i < h - 5; i++) shade[x + i][y + i] = i % 3 == 2 ? 4 : 1;
            }
        }
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int color;
            if (cube.material.equals("glow")) { // grey: the game multiplies it with the glow color
                double dx = Math.abs((x + 0.5) / w - 0.5) * 2, dy = Math.abs((y + 0.5) / h - 0.5) * 2;
                int light = (int) (255 - 70 * Math.max(dx, dy) * Math.max(dx, dy));
                color = light << 16 | light << 8 | light;
            } else {
                color = RAMPS.get(cube.material)[shade[x][y]];
            }
            image.setRGB(uv[0] + x, uv[1] + y, 0xFF000000 | color);
        }
    }

    static double noise(int x, int y, int seed) {
        long n = x * 374761393L + y * 668265263L + seed * 2147483647L;
        n = (n ^ (n >> 13)) * 1274126177L;
        return ((n ^ (n >> 16)) & 0xffff) / 65536.0;
    }

    static String model(List<Cube> cubes, String bone, String id, int size) {
        StringBuilder elements = new StringBuilder();
        for (Cube cube : cubes) {
            if (!cube.bone.equals(bone)) continue;
            boolean glow = cube.material.equals("glow");
            StringBuilder faces = new StringBuilder();
            for (String face : FACES) {
                int[] uv = cube.uv.get(face);
                double unit = 16.0 / size;
                faces.append(faces.isEmpty() ? "" : ", ").append("\"").append(face).append("\": {\"uv\": [").append(uv[0] * unit).append(", ")
                        .append(uv[1] * unit).append(", ").append((uv[0] + uv[2]) * unit).append(", ").append((uv[1] + uv[3]) * unit)
                        .append(uv.length > 4 ? "], \"rotation\": " + uv[4] : "]").append(", \"texture\": \"#0\", \"tintindex\": ").append(glow ? 1 : 0).append("}");
            }
            elements.append(elements.isEmpty() ? "" : ",\n  ").append("{\"from\": ").append(corner(cube.from)).append(", \"to\": ").append(corner(cube.to))
                    .append(glow ? ", \"light_emission\": 15" : "").append(", \"faces\": {").append(faces).append("}}");
        }
        String texture = "jfg:item/boss/" + id;
        return "{\"textures\": {\"0\": \"" + texture + "\", \"particle\": \"" + texture + "\"}, \"elements\": [\n  " + elements + "]}\n";
    }

    /** The bone's pivot is the middle of the model (8, 8, 8), which an item display puts at its own position. */
    static String corner(float[] at) {
        return "[" + (at[0] + 8) + ", " + (at[1] + 8) + ", " + (at[2] + 8) + "]";
    }

    static void write(Path path, BufferedImage image) throws Exception {
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "png", path.toFile());
    }

    // ---- Preview: a tiny software renderer that uses the plugin's own Animator ----

    static final class Preview {
        static final int W = 300, H = 330;

        static void make(Rig rig, List<Cube> cubes, BufferedImage texture, int glow, File folder, String id) throws Exception {
            folder.mkdirs();
            BufferedImage looks = sheet(4, 1);
            float[] turns = {25, 90, 180, -35};
            for (int i = 0; i < 4; i++) {
                Animator animator = new Animator(rig);
                draw(looks, i, 0, rig, cubes, texture, i == 3 ? 0xFF3B2E : glow, animator.step(10, 0, 0, 0), turns[i]);
            }
            ImageIO.write(looks, "png", new File(folder, id + "-look.png"));

            List<String> clips = new ArrayList<>(List.of("walk"));
            for (String name : rig.clipNames()) if (!name.equals("walk") && !name.equals("idle")) clips.add(name);
            int frames = 6;
            for (int page = 0; page * 5 < clips.size(); page++) {
                List<String> part = clips.subList(page * 5, Math.min(clips.size(), page * 5 + 5));
                BufferedImage sheet = sheet(frames, part.size());
                for (int row = 0; row < part.size(); row++) {
                    String name = part.get(row);
                    Animator animator = new Animator(rig);
                    if (id.equals("beastmaster")) animator.setRiding(Set.of("ride", "ride_stun", "volley", "whistle", "spawn").contains(name));
                    animator.step(10, 0, 0, 0);
                    boolean walk = name.equals("walk");
                    if (!walk) animator.play(name, 0);
                    else for (int i = 0; i < 30; i++) animator.step(1, 0.1f, 0, 0);
                    float length = walk ? rig.stride() / 0.1f : rig.clip(name).length();
                    Rig.Pose pose = null;
                    float time = 0, lowest = 0;
                    for (int i = 0; i < frames; i++) {
                        float until = walk ? (i + 1) * length / frames : name.equals("attack") || name.equals("pound") ? (i + 1) * 2.5f : (i + 1) * length / frames;
                        while (time < until) { pose = animator.step(1, walk ? 0.1f : 0, 0, 0); time++; lowest = Math.min(lowest, lowest(rig, cubes, pose)); }
                        draw(sheet, i, row, rig, cubes, texture, glow, pose, walk ? 70 : 35);
                    }
                    System.out.printf("  %s sinks %.1f px into the ground%n", name, -lowest);
                }
                ImageIO.write(sheet, "png", new File(folder, id + "-moves" + (page + 1) + ".png"));
                System.out.println("  moves" + (page + 1) + ": " + part);
            }
        }

        /** The Beastmaster on the War Beast, the way the game seats him: with the default sizes his feet are 26 pixels up. */
        static void pair(File file) throws Exception {
            BufferedImage sheet = sheet(6, 1);
            String[] beastClips = {"idle", "idle", "gallop", "idle", "stun", "stun"}, riderClips = {"ride", "volley", "ride", "whistle", "stun", "stun"};
            float[] turns = {35, 90, 80, -30, 40, 180}, looks = {0, 0, 0, 0, 0, 0};
            for (int i = 0; i < 6; i++) {
                float[][] depth = ground(sheet, i, 0, turns[i]);
                for (String id : List.of("war_beast", "beastmaster")) {
                    String text = Files.readString(RIGS.resolve(id + ".rig"));
                    Rig rig = Rig.read(new StringReader(text));
                    List<Cube> cubes = cubes(rig, text);
                    BufferedImage texture = paint(cubes, id);
                    Animator animator = new Animator(rig);
                    boolean rider = id.equals("beastmaster");
                    animator.setRiding(rider);
                    animator.play((rider ? riderClips : beastClips)[i], 0);
                    Rig.Pose pose = null;
                    for (int t = 0; t < 14; t++) pose = animator.step(1, 0, looks[i], 0);
                    Matrix4f view = view(turns[i]);
                    if (rider) view.translate(0, 26, 1).scale(1.6f / 1.5f);
                    parts(sheet, i, 0, depth, view, rig, cubes, texture, BOSSES.get(id), pose);
                }
            }
            ImageIO.write(sheet, "png", file);
        }

        static float lowest(Rig rig, List<Cube> cubes, Rig.Pose pose) {
            float lowest = 0;
            for (Cube c : cubes) for (int corner = 0; corner < 8; corner++) {
                int bone = rig.index(c.bone);
                Vector3f p = new Vector3f((corner & 1) == 0 ? c.from[0] : c.to[0], (corner & 2) == 0 ? c.from[1] : c.to[1], (corner & 4) == 0 ? c.from[2] : c.to[2]);
                lowest = Math.min(lowest, p.mul(pose.size[bone]).rotate(pose.turn[bone]).add(pose.at[bone]).y);
            }
            return lowest;
        }

        static BufferedImage sheet(int columns, int rows) {
            BufferedImage image = new BufferedImage(columns * W, rows * H, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) image.setRGB(x, y, (x / W + y / H) % 2 == 0 ? 0x9fb4c4 : 0x93a9ba);
            return image;
        }

        static void draw(BufferedImage out, int column, int row, Rig rig, List<Cube> cubes, BufferedImage texture, int glow, Rig.Pose pose, float turn) {
            parts(out, column, row, ground(out, column, row, turn), view(turn), rig, cubes, texture, glow, pose);
        }

        static Matrix4f view(float turn) {
            return new Matrix4f().translate(W / 2f, H * 0.83f, 0).scale(4.4f, -4.4f, 4.4f)
                    .rotateX((float) Math.toRadians(14)).rotateY((float) Math.toRadians(180 + turn));
        }

        static float[][] ground(BufferedImage out, int column, int row, float turn) {
            float[][] depth = new float[W][H];
            for (float[] d : depth) Arrays.fill(d, Float.NEGATIVE_INFINITY);
            // The model faces -z. Turn it towards the camera, which looks along -z from a little above.
            Matrix4f view = view(turn);
            for (int gx = -30; gx <= 30; gx += 1) for (int gz = -30; gz <= 30; gz += 1) if ((Math.floorDiv(gx, 8) + Math.floorDiv(gz, 8)) % 2 == 0) {
                Vector4f p = view.transform(new Vector4f(gx, 0, gz, 1));
                for (int dx = 0; dx < 4; dx++) for (int dy = 0; dy < 2; dy++) dot(out, column, row, depth, (int) p.x + dx, (int) p.y + dy, p.z - 40, 0x7f9678);
            }
            return depth;
        }

        static void parts(BufferedImage out, int column, int row, float[][] depth, Matrix4f view, Rig rig, List<Cube> cubes, BufferedImage texture, int glow, Rig.Pose pose) {
            for (Cube cube : cubes) {
                int bone = rig.index(cube.bone);
                Matrix4f matrix = new Matrix4f(view).translate(pose.at[bone]).rotate(pose.turn[bone]).scale(Math.max(0.0001f, pose.size[bone]));
                for (String face : FACES) quad(out, column, row, depth, matrix, cube, face, texture, glow);
            }
        }

        static void quad(BufferedImage out, int column, int row, float[][] depth, Matrix4f matrix, Cube c, String face, BufferedImage texture, int glow) {
            float x1 = c.from[0], y1 = c.from[1], z1 = c.from[2], x2 = c.to[0], y2 = c.to[1], z2 = c.to[2];
            // Top left, top right and bottom left of the face, as seen from outside.
            float[][] corner = switch (face) {
                case "north" -> new float[][]{{x2, y2, z1}, {x1, y2, z1}, {x2, y1, z1}};
                case "south" -> new float[][]{{x1, y2, z2}, {x2, y2, z2}, {x1, y1, z2}};
                case "east" -> new float[][]{{x2, y2, z2}, {x2, y2, z1}, {x2, y1, z2}};
                case "west" -> new float[][]{{x1, y2, z1}, {x1, y2, z2}, {x1, y1, z1}};
                case "up" -> new float[][]{{x1, y2, z1}, {x2, y2, z1}, {x1, y2, z2}};
                default -> new float[][]{{x1, y1, z2}, {x2, y1, z2}, {x1, y1, z1}};
            };
            Vector3f a = matrix.transformPosition(new Vector3f(corner[0])), u = matrix.transformPosition(new Vector3f(corner[1])).sub(a),
                    v = matrix.transformPosition(new Vector3f(corner[2])).sub(a);
            float area = u.x * v.y - u.y * v.x;
            if (area <= 0.0001f) return; // facing away
            Vector3f normal = new Vector3f(u).cross(v).normalize();
            boolean light = c.material.equals("glow");
            float bright = light ? 1 : Math.clamp(0.62f + 0.3f * Math.abs(normal.z) - 0.28f * normal.y + 0.1f * normal.x, 0.35f, 1.1f);
            int[] uv = c.uv.get(face);
            float minX = a.x + Math.min(0, u.x) + Math.min(0, v.x), maxX = a.x + Math.max(0, u.x) + Math.max(0, v.x);
            float minY = a.y + Math.min(0, u.y) + Math.min(0, v.y), maxY = a.y + Math.max(0, u.y) + Math.max(0, v.y);
            for (int x = (int) minX; x <= maxX; x++) for (int y = (int) minY; y <= maxY; y++) {
                float px = x + 0.5f - a.x, py = y + 0.5f - a.y;
                float s = (px * v.y - py * v.x) / area, t = (u.x * py - u.y * px) / area;
                if (s < 0 || t < 0 || s >= 1 || t >= 1) continue;
                int color = texture.getRGB(uv[0] + (int) (s * uv[2]), uv[1] + (int) (t * uv[3]));
                int tint = light ? glow : 0xFFFFFF, rgb = 0;
                for (int shift = 16; shift >= 0; shift -= 8) {
                    float value = (color >> shift & 255) * bright * (tint >> shift & 255) / 255f;
                    rgb |= Math.min(255, (int) value) << shift;
                }
                dot(out, column, row, depth, x, y, a.z + s * u.z + t * v.z, rgb);
            }
        }

        static void dot(BufferedImage out, int column, int row, float[][] depth, int x, int y, float z, int rgb) {
            if (x < 0 || y < 0 || x >= W || y >= H || z <= depth[x][y]) return;
            depth[x][y] = z;
            out.setRGB(column * W + x, row * H + y, rgb);
        }
    }
}
