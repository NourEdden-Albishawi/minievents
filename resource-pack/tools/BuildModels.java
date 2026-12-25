import net.playjfg.bosses.core.model.Animator;
import net.playjfg.bosses.core.model.Rig;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.io.File;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Makes the resource pack's boss models and textures from the plugin's models/<id>.rig files.
 * Needs the plugin's classes and JOML on the classpath. Run from the resource-pack folder, after DrawItems:
 *   java -cp <classes>;<joml> tools/BuildModels.java <vanilla items folder> [preview folder [ids to draw, or all [looks]]]
 * "looks" leaves out the pictures of the animations, which take the longest.
 */
public class BuildModels {

    static final int DETAIL = 4; // texture pixels per model pixel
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

    /**
     * @param detail special features (see Skin), or the pattern if it's only lines of light
     * @param faces  the sides it has. Sides that can never be seen are left out.
     * @param from   corners in model pixels, relative to the bone's pivot
     */
    record Cube(String bone, String material, String detail, List<String> faces, float[] from, float[] to, Map<String, int[]> uv) {
        float size(int axis) { return to[axis] - from[axis]; }
        /** Glowing lines, and everything between them is invisible. */
        boolean lines() { return material.equals("glow") && !detail.isEmpty(); }
    }

    static final List<String> FACES = List.of("north", "south", "east", "west", "up", "down");

    public static void main(String[] args) throws Exception {
        for (Map.Entry<String, Integer> boss : BOSSES.entrySet()) {
            if (args.length > 2 && !args[2].equals("all") && !List.of(args[2].split(",")).contains(boss.getKey())) continue; // only redraw these
            String id = boss.getKey(), text = Files.readString(RIGS.resolve(id + ".rig"));
            Rig rig = Rig.read(new StringReader(text));
            List<Cube> cubes = cubes(rig, text);
            BufferedImage texture = paint(rig, cubes, id);
            write(ASSETS.resolve("jfg/textures/item/boss/" + id + ".png"), texture);
            for (Rig.Bone bone : rig.bones()) {
                Files.createDirectories(ASSETS.resolve("jfg/models/boss/" + id));
                Files.createDirectories(ASSETS.resolve("jfg/items/boss/" + id));
                Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/" + bone.name() + ".json"), model(cubes, bone.name(), id, texture.getWidth()));
                Files.writeString(ASSETS.resolve("jfg/items/boss/" + id + "/" + bone.name() + ".json"), "{\"model\": " + item(id, bone.name(), boss.getValue()) + "}\n");
            }
            if (id.equals("blood_reaver")) Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/" + THROWN_AXE + ".json"), model(flying(cubes), THROWN_AXE, id, texture.getWidth()));
            if (id.equals("titan_reactor")) Files.writeString(ASSETS.resolve("jfg/models/boss/" + id + "/item.json"), inHand(model(whole(rig, cubes), "item", id, texture.getWidth())));
            System.out.println(id + ": " + rig.bones().size() + " parts, " + cubes.size() + " cubes, " + texture.getWidth() + "px texture, " + cubes.stream().mapToInt(c -> c.faces.size()).sum() + " faces, clips " + rig.clipNames());
            if (args.length > 1) Preview.make(rig, cubes, texture, boss.getValue(), new File(args[1]), id, args.length < 4);
        }
        // Thrown weapons are tagged like the items, so only players with the pack see the model.
        thrown(args[0], "armor_stand", "titan_stand", "titan_reactor", "item");
        thrown(args[0], "anvil", "titan_anchor", "titan", "anchor");
        thrown(args[0], "netherite_axe", "reaver_axe", "blood_reaver", THROWN_AXE);
        if (args.length > 1 && (args.length == 2 || args[2].equals("all") || args[2].contains("beastmaster"))) Preview.pair(new File(args[1], "beastmaster-ride.png"));
    }

    static final String THROWN_AXE = "thrown_axe";

    static void thrown(String vanillaItems, String item, String tag, String id, String bone) throws Exception {
        Files.writeString(ASSETS.resolve("minecraft/items/" + item + ".json"), "{\"model\": " + DrawItems.when("jfg:item_id", tag,
                item(id, bone, BOSSES.get(id)), DrawItems.untagged(Path.of(vanillaItems), item)) + "}\n");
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
            Map.of("up", "east", "down", "west", "south", "up", "north", "down", "east", "south", "west", "north").forEach((side, now) -> {
                if (c.faces.contains(side)) uv.put(now, now.equals("east") || now.equals("west") ? c.uv.get(side) : sideways(c.uv.get(side)));
            });
            turned.add(new Cube(THROWN_AXE, c.material, c.detail, FACES.stream().filter(uv::containsKey).toList(), from, to, uv));
        }
        return turned;
    }

    /** The reactor as an item: empty and all in one piece. */
    static List<Cube> whole(Rig rig, List<Cube> cubes) {
        List<Cube> all = new ArrayList<>();
        for (Cube c : cubes) {
            if (c.bone.startsWith("lights")) continue;
            Vector3f move = new Vector3f(rig.bones().get(rig.index(c.bone)).pivot()).sub(0, 15.5f, 0);
            float[] from = {c.from[0] + move.x, c.from[1] + move.y, c.from[2] + move.z}, to = {c.to[0] + move.x, c.to[1] + move.y, c.to[2] + move.z};
            all.add(new Cube("item", c.material, c.detail, c.faces, from, to, c.uv));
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
            String detail = w.length > 9 ? w[9] : "";
            cubes.add(cube(rig, w[1], w[2], detail, n[0], n));
            if (w[1].startsWith("r_")) cubes.add(cube(rig, "l_" + w[1].substring(2), w[2], mirrored(detail), -n[0] - n[3], n));
        }
        separate(cubes);
        for (Cube cube : cubes) if (!cube.lines()) cube.faces.removeIf(face -> hidden(cubes, cube, face));
        return cubes;
    }

    /** Two sides in exactly the same place would flicker. The later box gets a tiny bit bigger, so it always wins. */
    static void separate(List<Cube> cubes) {
        for (int i = 0; i < cubes.size(); i++) for (int axis = 0; axis < 3; axis++) for (int end = 0; end < 2; end++) {
            Cube cube = cubes.get(i);
            float[] side = end == 0 ? cube.from : cube.to;
            for (int j = 0; j < i; j++) {
                Cube other = cubes.get(j);
                int a = (axis + 1) % 3, b = (axis + 2) % 3;
                if (!other.bone.equals(cube.bone) || Math.abs((end == 0 ? other.from : other.to)[axis] - side[axis]) > 0.02f
                        || other.to[a] <= cube.from[a] || other.from[a] >= cube.to[a] || other.to[b] <= cube.from[b] || other.from[b] >= cube.to[b]) continue;
                side[axis] = (end == 0 ? other.from : other.to)[axis] + (end == 0 ? -0.04f : 0.04f);
                j = -1; // it may now be where another one is
            }
        }
    }

    static String mirrored(String detail) {
        int colon = detail.indexOf(':') + 1;
        return colon == 0 ? detail : detail.substring(0, colon) + detail.substring(colon).replace('e', '#').replace('w', 'e').replace('#', 'w');
    }

    /** True if other boxes of the same part cover this side completely. */
    static boolean hidden(List<Cube> cubes, Cube cube, String face) {
        float[][] corner = corners(cube, face);
        Vector3f out = normal(face).mul(0.03f);
        int across = Math.max(2, (int) (length(corner[0], corner[1]) * 2)), down = Math.max(2, (int) (length(corner[0], corner[2]) * 2));
        for (int x = 0; x <= across; x++) for (int y = 0; y <= down; y++) {
            float s = Math.clamp((float) x / across, 0.01f, 0.99f), t = Math.clamp((float) y / down, 0.01f, 0.99f);
            Vector3f p = on(corner, s, t).add(out);
            boolean covered = false;
            for (Cube other : cubes) {
                if (other == cube || other.lines() || !other.bone.equals(cube.bone)) continue;
                covered |= p.x > other.from[0] && p.x < other.to[0] && p.y > other.from[1] && p.y < other.to[1] && p.z > other.from[2] && p.z < other.to[2];
            }
            if (!covered) return false;
        }
        return true;
    }

    static float length(float[] a, float[] b) {
        return new Vector3f(a).distance(new Vector3f(b));
    }

    static Vector3f on(float[][] corner, float s, float t) {
        Vector3f a = new Vector3f(corner[0]);
        return new Vector3f(corner[1]).sub(a).mul(s).add(new Vector3f(corner[2]).sub(a).mul(t)).add(a);
    }

    static Vector3f normal(String face) {
        return switch (face) {
            case "north" -> new Vector3f(0, 0, -1);
            case "south" -> new Vector3f(0, 0, 1);
            case "east" -> new Vector3f(1, 0, 0);
            case "west" -> new Vector3f(-1, 0, 0);
            case "up" -> new Vector3f(0, 1, 0);
            default -> new Vector3f(0, -1, 0);
        };
    }

    /** Top left, top right and bottom left of a side, as seen from outside. */
    static float[][] corners(Cube c, String face) {
        float x1 = c.from[0], y1 = c.from[1], z1 = c.from[2], x2 = c.to[0], y2 = c.to[1], z2 = c.to[2];
        return switch (face) {
            case "north" -> new float[][]{{x2, y2, z1}, {x1, y2, z1}, {x2, y1, z1}};
            case "south" -> new float[][]{{x1, y2, z2}, {x2, y2, z2}, {x1, y1, z2}};
            case "east" -> new float[][]{{x2, y2, z2}, {x2, y2, z1}, {x2, y1, z2}};
            case "west" -> new float[][]{{x1, y2, z1}, {x1, y2, z2}, {x1, y1, z1}};
            case "up" -> new float[][]{{x1, y2, z1}, {x2, y2, z1}, {x1, y2, z2}};
            default -> new float[][]{{x1, y1, z2}, {x2, y1, z2}, {x1, y1, z1}};
        };
    }

    static Cube cube(Rig rig, String bone, String material, String detail, float x, float[] n) {
        int index = rig.index(bone);
        if (index < 0 || !material.equals("glow") && !Skin.MATERIALS.containsKey(material)) throw new IllegalStateException(bone + " " + material);
        Vector3f pivot = rig.bones().get(index).pivot();
        float[] from = {x - pivot.x, n[1] - pivot.y, n[2] - pivot.z};
        float[] to = {from[0] + n[3], from[1] + n[4], from[2] + n[5]};
        for (int i = 0; i < 3; i++) if (from[i] < -24 || to[i] > 24) throw new IllegalStateException(bone + " cube is too far from its pivot: " + Arrays.toString(n));
        List<String> faces = new ArrayList<>(FACES);
        int colon = detail.indexOf(':');
        if (colon > 0) {
            String only = detail.substring(colon + 1);
            faces.removeIf(face -> only.indexOf(face.charAt(0)) < 0);
            detail = detail.substring(0, colon);
        }
        return new Cube(bone, material, detail, faces, from, to, new HashMap<>());
    }

    // ---- Texture ----

    static BufferedImage paint(Rig rig, List<Cube> cubes, String id) {
        record Area(Cube cube, String face, int w, int h) {}
        List<Area> areas = new ArrayList<>();
        for (Cube cube : cubes) for (String face : cube.faces) {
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
            areas.parallelStream().forEach(a -> {
                int[] at = a.cube.uv.get(a.face);
                int seed = Math.abs((id + cubes.indexOf(a.cube) + a.face).hashCode()) % 100000;
                if (a.cube.lines()) Skin.lines(image, at[0], at[1], a.w, a.h, a.cube.detail, seed);
                else if (a.cube.material.equals("glow")) Skin.glow(image, at[0], at[1], a.w, a.h, seed);
                else Skin.paint(image, at[0], at[1], a.w, a.h, a.face, a.cube.material, a.cube.detail, shade(rig, cubes, a.cube, a.face, a.w, a.h), seed);
            });
            return image;
        }
    }

    static int pixels(float length) {
        return Math.max(1, Math.round(length * DETAIL));
    }

    /** Directions over a surface, z away from it. Steep ones count more, as with real light. */
    static final float[][] RAYS = rays();

    static float[][] rays() {
        List<float[]> rays = new ArrayList<>();
        int[] count = {4, 8, 12};
        float[] radius = {0.3f, 0.62f, 0.88f};
        for (int ring = 0; ring < 3; ring++) for (int i = 0; i < count[ring]; i++) {
            double angle = 2 * Math.PI * (i + 0.5 * ring) / count[ring];
            rays.add(new float[]{(float) Math.cos(angle) * radius[ring], (float) Math.sin(angle) * radius[ring], (float) Math.sqrt(1 - radius[ring] * radius[ring])});
        }
        return rays.toArray(float[][]::new);
    }

    /** How much light other boxes keep away from every pixel of a side: 0 = none, 1 = all. A little more near the ground. */
    static float[] shade(Rig rig, List<Cube> cubes, Cube cube, String face, int w, int h) {
        float reach = 5;
        float[][] corner = corners(cube, face);
        Vector3f pivot = rig.bones().get(rig.index(cube.bone)).pivot(), n = normal(face);
        Vector3f u = new Vector3f(corner[1]).sub(new Vector3f(corner[0])).normalize(), v = new Vector3f(corner[2]).sub(new Vector3f(corner[0])).normalize();
        record Box(Vector3f from, Vector3f to, float weight) {}
        List<Box> near = new ArrayList<>();
        Vector3f low = new Vector3f(cube.from).add(pivot).sub(reach, reach, reach), high = new Vector3f(cube.to).add(pivot).add(reach, reach, reach);
        for (Cube other : cubes) {
            if (other == cube || other.material.equals("glow")) continue;
            Vector3f at = rig.bones().get(rig.index(other.bone)).pivot(), from = new Vector3f(other.from).add(at), to = new Vector3f(other.to).add(at);
            if (from.x > high.x || from.y > high.y || from.z > high.z || to.x < low.x || to.y < low.y || to.z < low.z) continue;
            near.add(new Box(from, to, other.bone.equals(cube.bone) ? 1 : 0.55f)); // other parts move away
        }
        float[] shade = new float[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            Vector3f p = on(corner, (x + 0.5f) / w, (y + 0.5f) / h).add(pivot).add(n.x * 0.04f, n.y * 0.04f, n.z * 0.04f);
            float sum = 0;
            for (float[] ray : RAYS) {
                Vector3f d = new Vector3f(u).mul(ray[0]).add(v.x * ray[1], v.y * ray[1], v.z * ray[1]).add(n.x * ray[2], n.y * ray[2], n.z * ray[2]);
                float dark = 0;
                for (Box box : near) dark = Math.max(dark, box.weight * (1 - Math.min(reach, hit(p, d, box.from, box.to)) / reach));
                sum += dark;
            }
            shade[y * w + x] = Math.min(1, sum / RAYS.length * 1.3f + Math.max(0, 0.16f - p.y * 0.012f));
        }
        return shade;
    }

    /** How far a ray goes until it hits a box. */
    static float hit(Vector3f p, Vector3f d, Vector3f from, Vector3f to) {
        float in = 0, out = 100;
        for (int axis = 0; axis < 3; axis++) {
            float speed = d.get(axis), start = p.get(axis);
            if (Math.abs(speed) < 1e-5f) {
                if (start < from.get(axis) || start > to.get(axis)) return 100;
                continue;
            }
            float a = (from.get(axis) - start) / speed, b = (to.get(axis) - start) / speed;
            in = Math.max(in, Math.min(a, b));
            out = Math.min(out, Math.max(a, b));
        }
        return in <= out ? in : 100;
    }

    static String model(List<Cube> cubes, String bone, String id, int size) {
        StringBuilder elements = new StringBuilder();
        for (Cube cube : cubes) {
            if (!cube.bone.equals(bone)) continue;
            boolean glow = cube.material.equals("glow");
            StringBuilder faces = new StringBuilder();
            for (String face : cube.faces) {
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
        ImageIO.write(small(image), "png", path.toFile());
    }

    /** The same picture with a list of its colors, which makes the file much smaller. */
    static BufferedImage small(BufferedImage image) {
        Map<Integer, Integer> colors = new LinkedHashMap<>();
        colors.put(0, 0);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) colors.putIfAbsent(image.getRGB(x, y), colors.size());
        if (colors.size() > 256) return image;
        int[] list = colors.keySet().stream().mapToInt(i -> i).toArray();
        IndexColorModel model = new IndexColorModel(8, list.length, list, 0, true, 0, DataBuffer.TYPE_BYTE);
        BufferedImage indexed = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_INDEXED, model);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) indexed.getRaster().setSample(x, y, 0, colors.get(image.getRGB(x, y)));
        return indexed;
    }

    // ---- Preview: a tiny software renderer that uses the plugin's own Animator ----

    static final class Preview {
        /** Size of one picture. The looks are drawn twice as big as the moves. */
        static int W = 300, H = 330;
        static float fit = 1;
        static final Set<String> QUICK = Set.of("attack", "attack_b", "attack_c", "pound", "land", "stab", "slash_a", "slash_b", "combo_a", "combo_b");

        static void zoom(int times) {
            W = 300 * times;
            H = 330 * times;
        }

        static void make(Rig rig, List<Cube> cubes, BufferedImage texture, int glow, File folder, String id, boolean moves) throws Exception {
            folder.mkdirs();
            zoom(2);
            float top = 0;
            for (Cube c : cubes) top = Math.max(top, c.to[1] + rig.bones().get(rig.index(c.bone)).pivot().y);
            fit = Math.clamp(48 / top, 0.9f, 1.9f); // small ones are drawn bigger
            BufferedImage looks = sheet(4, 1);
            float[] turns = {25, 90, 180, -35};
            for (int i = 0; i < 4; i++) {
                Animator animator = new Animator(rig);
                draw(looks, i, 0, rig, cubes, texture, i == 3 ? 0xFF3B2E : glow, animator.step(10, 0, 0, 0), turns[i]);
            }
            ImageIO.write(looks, "png", new File(folder, id + "-look.png"));
            fit = 1;
            if (!moves) return;
            zoom(1);

            // The moments each row shows, in ticks. Deaths get two rows, and quick hits are shown while they happen.
            record Row(String name, float[] at) { }
            List<String> clips = new ArrayList<>(List.of("walk"));
            for (String name : rig.clipNames()) if (!name.equals("walk") && !name.equals("idle")) clips.add(name);
            int frames = 6;
            List<Row> rows = new ArrayList<>();
            for (String name : clips) {
                float length = name.equals("walk") ? rig.stride() / 0.1f : rig.clip(name).length();
                int count = name.equals("death") ? frames * 2 : frames;
                float[] at = new float[count];
                for (int i = 0; i < count; i++) at[i] = QUICK.contains(name) ? (i + 1) * 2.5f : (i + 1) * length / count;
                for (int from = 0; from < count; from += frames) rows.add(new Row(name, Arrays.copyOfRange(at, from, from + frames)));
            }
            for (int page = 0; page * 5 < rows.size(); page++) {
                List<Row> part = rows.subList(page * 5, Math.min(rows.size(), page * 5 + 5));
                BufferedImage sheet = sheet(frames, part.size());
                for (int row = 0; row < part.size(); row++) {
                    String name = part.get(row).name;
                    Animator animator = new Animator(rig);
                    if (id.equals("beastmaster")) animator.setRiding(Set.of("ride", "ride_stun", "volley", "whistle", "spawn").contains(name));
                    animator.step(10, 0, 0, 0);
                    boolean walk = name.equals("walk");
                    if (!walk) animator.play(name, 0);
                    else for (int i = 0; i < 30; i++) animator.step(1, 0.1f, 0, 0);
                    Rig.Pose pose = null;
                    float time = 0, lowest = 0;
                    for (int i = 0; i < frames; i++) {
                        while (time < part.get(row).at[i]) { pose = animator.step(1, walk ? 0.1f : 0, 0, 0); time++; lowest = Math.min(lowest, lowest(rig, cubes, pose)); }
                        draw(sheet, i, row, rig, cubes, texture, glow, pose, walk ? 70 : 35);
                    }
                    System.out.printf("  %s sinks %.1f px into the ground%n", name, -lowest);
                }
                ImageIO.write(sheet, "png", new File(folder, id + "-moves" + (page + 1) + ".png"));
                System.out.println("  moves" + (page + 1) + ": " + part.stream().map(Row::name).toList());
            }
        }

        /** The Beastmaster on the War Beast, the way the game seats him: with the default sizes his feet are 26 pixels up. */
        static void pair(File file) throws Exception {
            zoom(2);
            BufferedImage sheet = sheet(4, 1);
            String[] beastClips = {"idle", "gallop", "idle", "stun"}, riderClips = {"ride", "ride", "whistle", "stun"};
            float[] turns = {35, 80, -30, 180}, looks = {0, 0, 0, 0};
            Map<String, Rig> rigs = new HashMap<>();
            Map<String, List<Cube>> boxes = new HashMap<>();
            Map<String, BufferedImage> textures = new HashMap<>();
            for (String id : List.of("war_beast", "beastmaster")) {
                String text = Files.readString(RIGS.resolve(id + ".rig"));
                rigs.put(id, Rig.read(new StringReader(text)));
                boxes.put(id, cubes(rigs.get(id), text));
                textures.put(id, paint(rigs.get(id), boxes.get(id), id));
            }
            for (int i = 0; i < 4; i++) {
                float[][] depth = ground(sheet, i, 0, turns[i]);
                for (String id : List.of("war_beast", "beastmaster")) {
                    Rig rig = rigs.get(id);
                    List<Cube> cubes = boxes.get(id);
                    BufferedImage texture = textures.get(id);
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
            return new Matrix4f().translate(W / 2f, H * 0.83f, 0).scale(W * 0.01467f * fit, -W * 0.01467f * fit, W * 0.01467f * fit)
                    .rotateX((float) Math.toRadians(14)).rotateY((float) Math.toRadians(180 + turn));
        }

        static float[][] ground(BufferedImage out, int column, int row, float turn) {
            float[][] depth = new float[W][H];
            for (float[] d : depth) Arrays.fill(d, Float.NEGATIVE_INFINITY);
            // The model faces -z. Turn it towards the camera, which looks along -z from a little above.
            Matrix4f view = view(turn);
            for (float step = 0.9f / (W * 0.01467f * fit), gx = -30; gx <= 30; gx += step) for (float gz = -30; gz <= 30; gz += step) {
                Vector4f p = view.transform(new Vector4f(gx, 0, gz, 1));
                boolean field = (Math.floorDiv((int) Math.floor(gx), 8) + Math.floorDiv((int) Math.floor(gz), 8)) % 2 == 0;
                dot(out, column, row, depth, (int) p.x, (int) p.y, p.z - 40, field ? 0x7f9678 : 0x8aa183);
            }
            return depth;
        }

        static void parts(BufferedImage out, int column, int row, float[][] depth, Matrix4f view, Rig rig, List<Cube> cubes, BufferedImage texture, int glow, Rig.Pose pose) {
            for (Cube cube : cubes) {
                int bone = rig.index(cube.bone);
                Matrix4f matrix = new Matrix4f(view).translate(pose.at[bone]).rotate(pose.turn[bone]).scale(Math.max(0.0001f, pose.size[bone]));
                for (String face : cube.faces) quad(out, column, row, depth, matrix, cube, face, texture, glow);
            }
        }

        static void quad(BufferedImage out, int column, int row, float[][] depth, Matrix4f matrix, Cube c, String face, BufferedImage texture, int glow) {
            float[][] corner = corners(c, face);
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
                if (color >>> 24 < 128) continue; // between the lines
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
