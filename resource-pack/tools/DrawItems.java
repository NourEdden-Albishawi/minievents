import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Draws the boss item textures and writes the item files of the resource pack.
 * Run from the resource-pack folder: java tools/DrawItems.java <folder with the vanilla assets/minecraft/items files>
 *
 * Each item is a 16x16 map. A letter is a material (shaded and outlined automatically), '+' glows in the item's
 * accent color, '*' is a white sparkle, '.' is empty. 8 characters wide = mirrored.
 */
public class DrawItems {

    record Item(String id, String vanilla, String accent, String map) {}

    /** Material: dark outline to highlight. */
    static final Map<Character, String[]> RAMPS = Map.ofEntries(
            Map.entry('T', new String[]{"2b333c", "5b6874", "8492a0", "b4c2ce", "e8f4ff"}),  // titanium
            Map.entry('D', new String[]{"1a1f26", "2f3842", "434e5a", "5b6874", "7d8b99"}),  // dark metal
            Map.entry('I', new String[]{"1c4c80", "3b82c4", "5fb8ff", "a6e0ff", "f0fdff"}),  // ice
            Map.entry('R', new String[]{"3a0207", "7a0a12", "b3141f", "e8353b", "ff8f86"}),  // blood
            Map.entry('L', new String[]{"33200f", "5a3a1e", "7d532d", "a67543", "d9a066"}),  // leather
            Map.entry('G', new String[]{"5c3a05", "a86f12", "dfa325", "ffd34f", "fff3b0"}),  // gold
            Map.entry('F', new String[]{"6b1d02", "c4470a", "ff7f1c", "ffb940", "fff0a8"}),  // ember
            Map.entry('S', new String[]{"24252b", "45474f", "646772", "878b98", "b3b8c6"}),  // stone
            Map.entry('W', new String[]{"57503f", "a39a80", "cdc4a8", "ebe4cd", "ffffff"}),  // bone
            Map.entry('M', new String[]{"42121a", "74222b", "9c3a35", "c4584a", "ee9378"})); // flesh

    static final List<Item> ITEMS = List.of(
            new Item("titans_heart", "beacon", "4fe3ff", """
                    ........
                    ..TTTT..
                    .TTTTTT.
                    TTTTTTTT
                    TTTDDDTT
                    TTTDDDDD
                    TTTDD+++
                    TTTDD+**
                    .TTTD+**
                    .TTTDD++
                    ..TTTDDD
                    ...TTTDD
                    ....TTTT
                    .....TTT
                    ......TT
                    ........"""),
            new Item("titanium_plating", "iron_ingot", "4fe3ff", """
                    ................
                    ..TTTTTTTTTTTT..
                    .TTTTTTTTTTTTTT.
                    .TTDTTTTTTTTDTT.
                    .TTTTTTTTTTTTTT.
                    .TTTTTTTTTTTTTT.
                    .TTTTTDDDDTTTTT.
                    .TTTTTD++DTTTTT.
                    .TTTTTD++DTTTTT.
                    .TTTTTDDDDTTTTT.
                    .TTTTTTTTTTTTTT.
                    .TTTTTTTTTTTTTT.
                    .TTDTTTTTTTTDTT.
                    .TTTTTTTTTTTTTT.
                    ..TTTTTTTTTTTT..
                    ................"""),
            new Item("titanium_scrap", "iron_nugget", "4fe3ff", """
                    ................
                    ................
                    .......TTT......
                    ......TTTTT.....
                    .....TTTTTTT....
                    ....TTTTTTTT....
                    ...TTTTTTTT.....
                    ...TTTTTTT.TT...
                    ....TTTTT.TTTT..
                    .....TTT.TTTTTT.
                    ..TT....TTTTTTT.
                    .TTTTT..TTTTTT..
                    .TTTTTT..TTTT...
                    ..TTTT..........
                    ................
                    ................"""),
            new Item("titan_summoning_core", "heavy_core", "ff5a4a", """
                    ........
                    ....DDDD
                    ..DDDDDD
                    .DDDTTTT
                    .DDTTTTT
                    DDTTTRRR
                    DDTTRR++
                    DDTTR+**
                    DDTTR+**
                    DDTTRR++
                    DDTTTRRR
                    .DDTTTTT
                    .DDDTTTT
                    ..DDDDDD
                    ....DDDD
                    ........"""),
            new Item("titan_helmet", "iron_helmet", "4fe3ff", """
                    ........
                    ........
                    .....TTT
                    ...TTTTT
                    ..TTTTTT
                    ..TTTTTT
                    ..TTTTTT
                    ..TTDDDD
                    ..TTD+++
                    ..TTDDDD
                    ..TTT.TT
                    ..TTT.TT
                    ..TTT...
                    ........
                    ........
                    ........"""),
            new Item("titan_chestplate", "iron_chestplate", "4fe3ff", """
                    ........
                    .TTTT...
                    TTTTTT..
                    TTTTTTT.
                    TTTTTTTT
                    TTTTTTTT
                    .TTTTTDD
                    ...TTD++
                    ...TTD+*
                    ...TTD++
                    ...TTTDD
                    ...TTTTT
                    ...TTTTT
                    ...DDDDD
                    ....DDDD
                    ........"""),
            new Item("titan_leggings", "iron_leggings", "4fe3ff", """
                    ........
                    ...DDDDD
                    ...DDDD+
                    ...TTTTT
                    ...TTTTT
                    ...TTTTT
                    ...TTTT.
                    ...TTTT.
                    ...T++T.
                    ...TTTT.
                    ...TTTT.
                    ...TTTT.
                    ...TTTT.
                    ...DDDD.
                    ........
                    ........"""),
            new Item("titan_boots", "iron_boots", "4fe3ff", """
                    ........
                    ........
                    ........
                    ........
                    ..TTTT..
                    ..TTTT..
                    ..TTTT..
                    ..T++T..
                    ..TTTT..
                    .TTTTT..
                    TTTTTT..
                    TTTTTT..
                    DDDDDD..
                    ........
                    ........
                    ........"""),
            new Item("frost_ember", "blaze_powder", "fff6c8", """
                    ................
                    ................
                    ........F.......
                    .......FF.......
                    ......FFFF......
                    ..F...FFFFF.....
                    .....FFFFFF.F...
                    ....FFFFFFFF....
                    ....FFF++FFFF...
                    ...FFF+++FFFF...
                    ...FFF+**+FFF...
                    ...FFF+**+FFF...
                    ....FFF++FFF....
                    .....FFFFFF.....
                    ................
                    ................"""),
            new Item("frozen_core", "heart_of_the_sea", "c8f6ff", """
                    ........
                    .......I
                    .....III
                    ...IIIII
                    ..IIIIII
                    .IIII+II
                    .IIIII++
                    .III++**
                    .III++**
                    .IIIII++
                    .IIII+II
                    ..IIIIII
                    ...IIIII
                    .....III
                    .......I
                    ........"""),
            new Item("frost_shard", "prismarine_shard", "ffffff", """
                    ................
                    ............II..
                    ..........IIII..
                    .........IIII...
                    ........IIIII...
                    .......IIII+....
                    ......IIII+I....
                    .....IIII+I.....
                    ....IIII+II.....
                    ....III+II......
                    ...III+II.......
                    ...IIIII........
                    ..IIIII.........
                    ..IIII..........
                    ..II............
                    ................"""),
            new Item("frost_lantern", "soul_lantern", "9cf0ff", """
                    ......DD
                    .....DD.
                    .....DDD
                    ....DDDD
                    ...DDDDD
                    ..DDDDDD
                    ..DIIIII
                    ..DII+++
                    ..DI++**
                    ..DI+***
                    ..DI++**
                    ..DII+++
                    ..DIIIII
                    ..DDDDDD
                    ...DDDDD
                    ........"""),
            new Item("coolant_cell", "blue_ice", "8df5ff", """
                    ........
                    .....DDD
                    ....DDDD
                    ...TTTTT
                    ...TTTTT
                    ...TIIII
                    ...TII++
                    ...TI++*
                    ...TI++*
                    ...TI++*
                    ...TII++
                    ...TIIII
                    ...TTTTT
                    ...TTTTT
                    ....DDDD
                    ........"""),
            new Item("bloodstone", "redstone_block", "ffb0a6", """
                    ........
                    ........
                    ...RRRRR
                    ..RRRRRR
                    .RRRR+RR
                    RRRR+RRR
                    RRRRRRRR
                    .RRRRRRR
                    .RRRRRR+
                    ..RRRRRR
                    ...RRRR+
                    ....RRRR
                    .....RRR
                    ......RR
                    .......R
                    ........"""),
            new Item("blood_shard", "redstone", "ff9c92", """
                    ................
                    ....RR..........
                    ....RRR.........
                    ....RRRR........
                    .....RRR+.......
                    .....RRRR.......
                    ......RR+R......
                    ......RRRR......
                    ..R....RR+R.....
                    ..RR...RRRRR....
                    ..RRR...RR+R....
                    ...RRR..RRRRR...
                    ...RRRR..RRRR...
                    ....RRR....RR...
                    .....R..........
                    ................"""),
            new Item("reavers_whetstone", "flint", "ff5148", """
                    ................
                    ................
                    ..........SSS...
                    ........SSSSSS..
                    .......SSSSSSS..
                    ......SSSSS+SS..
                    .....SSSSS+SSS..
                    ....SSSSS+SSS...
                    ...SSSSS+SSS....
                    ..SSSSS+SSS.....
                    ..SSSS+SSS......
                    ..SSS+SSS.......
                    ..RRSSSS........
                    ..RRRSS.........
                    ...RR...........
                    ................"""),
            new Item("beast_heart", "resin_clump", "ffcf70", """
                    ................
                    .......LL..MM...
                    ......LLL.MMM...
                    ...MMMLLLMMM....
                    ..MMMMMLMMMMMM..
                    .MMMMMMMMMMMMMM.
                    .MMM+MMMMMM+MMM.
                    .MMMM+MMMM+MMMM.
                    .MMMMM++++MMMMM.
                    ..MMMMM++MMMMM..
                    ..MMMMM+MMMMMM..
                    ...MMM+MMMMMM...
                    ....MMMMMMMM....
                    .....MMMMMM.....
                    ......MMMM......
                    ................"""),
            new Item("thick_hide", "leather", "ffcf70", """
                    ........
                    .LL....L
                    .LLL.LLL
                    ..LLLLLL
                    ..LLLLLL
                    ..LLLLLL
                    .LLLLLLL
                    .LLLLLLL
                    ..LLLLLL
                    ..LLLLLL
                    ..LLLLLL
                    .LLLLLLL
                    LLLLLLLL
                    LLL..LLL
                    .L....LL
                    ........"""),
            new Item("hunters_charm", "rabbit_foot", "b6e36b", """
                    .....LLL
                    ....LL..
                    ...LL...
                    ...LL...
                    ...LL...
                    ....LLLL
                    ...GGGGG
                    ..GGGGGG
                    ..GGG+++
                    ..GGG+**
                    ..GGG+++
                    ..GGGGGG
                    ...GGGGG
                    ...WW.WW
                    ...WW.WW
                    ....W..W"""),
            new Item("beast_whistle", "goat_horn", "b6e36b", """
                    ................
                    ..WWW...........
                    .WWWWW..........
                    .WWWWWW.........
                    .WWWWWW.........
                    .WWWWWWW........
                    ..WWWWWW........
                    ..WWWWWWW.......
                    ...WWWWWWW......
                    ...LLWWWWWW.....
                    ....LLL+WWWWGG..
                    .....LLLWWWGGGG.
                    ......LLLWWGGGG.
                    .........WWGGG..
                    ................
                    ................"""));

    /** Trophies keep the winner's head and get a pedestal under it. */
    static final Map<String, String[]> TROPHIES = new LinkedHashMap<>(Map.of(
            "titan_trophy", new String[]{"T", "4fe3ff"}, "warden_trophy", new String[]{"I", "f0fdff"},
            "reaver_trophy", new String[]{"R", "ffd34f"}, "beastmaster_trophy", new String[]{"L", "b6e36b"}));

    public static void main(String[] args) throws Exception {
        Path vanilla = Path.of(args[0]), assets = Path.of("pack", "assets");
        Map<String, List<String>> byVanilla = new TreeMap<>();
        List<BufferedImage> sheet = new ArrayList<>();
        for (Item item : ITEMS) {
            BufferedImage image = draw(item);
            sheet.add(image);
            png(image, assets.resolve("jfg/textures/item/" + item.id + ".png"));
            write(assets.resolve("jfg/models/item/" + item.id + ".json"),
                    "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"jfg:item/" + item.id + "\"}}\n");
            byVanilla.computeIfAbsent(item.vanilla, k -> new ArrayList<>()).add(item.id);
        }
        for (Map.Entry<String, List<String>> entry : byVanilla.entrySet()) {
            String model = vanillaModel(vanilla, entry.getKey());
            for (String id : entry.getValue()) model = when(id, "{\"type\": \"minecraft:model\", \"model\": \"jfg:item/" + id + "\"}", model);
            write(assets.resolve("minecraft/items/" + entry.getKey() + ".json"), "{\"model\": " + model + "}\n");
        }
        String head = vanillaModel(vanilla, "player_head"), heads = head;
        for (String id : new TreeSet<>(TROPHIES.keySet())) {
            String[] look = TROPHIES.get(id);
            BufferedImage image = pedestal(RAMPS.get(look[0].charAt(0)), look[1]);
            sheet.add(image);
            png(image, assets.resolve("jfg/textures/item/" + id + ".png"));
            write(assets.resolve("jfg/models/item/" + id + ".json"), pedestalModel(id));
            heads = when(id, "{\"type\": \"minecraft:composite\", \"models\": [{\"type\": \"minecraft:model\", \"model\": \"jfg:item/"
                    + id + "\"}, " + head + "]}", heads);
        }
        write(assets.resolve("minecraft/items/player_head.json"), "{\"model\": " + heads + "}\n");
        if (args.length > 1) preview(sheet, new File(args[1]));
        System.out.println(ITEMS.size() + " items, " + TROPHIES.size() + " trophies");
    }

    /** Only stacks tagged with this boss item id get the model. Everything else stays vanilla. */
    static String when(String id, String then, String otherwise) {
        return "{\"type\": \"minecraft:condition\", \"property\": \"minecraft:component\", \"predicate\": \"minecraft:custom_data\", "
                + "\"value\": {\"PublicBukkitValues\": {\"jfg:item_id\": \"" + id + "\"}},\n\"on_true\": " + then + ",\n\"on_false\": " + otherwise + "}";
    }

    static String vanillaModel(Path vanilla, String item) throws Exception {
        String json = Files.readString(vanilla.resolve(item + ".json")).strip();
        int start = json.indexOf('{', json.indexOf("\"model\"")), depth = 0;
        for (int i = start; i < json.length(); i++) {
            if (json.charAt(i) == '{') depth++;
            if (json.charAt(i) == '}' && --depth == 0) return json.substring(start, i + 1);
        }
        throw new IllegalStateException(item);
    }

    static BufferedImage draw(Item item) {
        char[][] map = new char[16][];
        String[] rows = item.map.split("\n");
        if (rows.length != 16) throw new IllegalStateException(item.id + " has " + rows.length + " rows");
        for (int y = 0; y < 16; y++) {
            String row = rows[y].length() == 8 ? rows[y] + new StringBuilder(rows[y]).reverse() : rows[y];
            if (row.length() != 16) throw new IllegalStateException(item.id + " row " + y);
            map[y] = row.toCharArray();
        }
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            char c = map[y][x];
            if (c == '.') continue;
            if (c == '*') { image.setRGB(x, y, 0xFFFFFFFF); continue; }
            if (c == '+') { image.setRGB(x, y, rgb(item.accent)); continue; }
            int shade;
            if (empty(map, x, y - 1) || empty(map, x - 1, y) || empty(map, x, y + 1) || empty(map, x + 1, y)) shade = 0;
            else {
                boolean lit = edge(map, x, y - 1, c) || edge(map, x - 1, y, c);
                boolean dim = edge(map, x, y + 1, c) || edge(map, x + 1, y, c);
                shade = lit && !dim ? 4 : dim && !lit ? 1 : (x * 7 + y * 13 + x * y) % 5 < 2 ? 2 : 3;
            }
            image.setRGB(x, y, rgb(RAMPS.get(c)[shade]));
        }
        return image;
    }

    static boolean empty(char[][] map, int x, int y) {
        return x < 0 || y < 0 || x > 15 || y > 15 || map[y][x] == '.';
    }

    /** The next pixel is the outline, or another material. */
    static boolean edge(char[][] map, int x, int y, char own) {
        return map[y][x] != own && Character.isLetter(map[y][x])
                || empty(map, x, y - 1) || empty(map, x - 1, y) || empty(map, x, y + 1) || empty(map, x + 1, y);
    }

    static BufferedImage pedestal(String[] ramp, String accent) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            boolean border = x == 0 || y == 0 || x == 15 || y == 15;
            int shade = border ? 1 : x == 1 || y == 1 ? 4 : (x * 7 + y * 13 + x * y) % 5 < 2 ? 2 : 3;
            image.setRGB(x, y, y == 14 && !border ? rgb(accent) : rgb(ramp[shade]));
        }
        return image;
    }

    static String pedestalModel(String id) {
        return """
                {"parent": "minecraft:item/template_skull", "textures": {"0": "jfg:item/%s", "particle": "jfg:item/%s"},
                 "elements": [%s, %s]}
                """.formatted(id, id, box(2, -4, 2, 14, -2, 14), box(3, -2, 3, 13, 0, 13));
    }

    static String box(int x1, int y1, int z1, int x2, int y2, int z2) {
        StringBuilder faces = new StringBuilder();
        for (String face : List.of("north", "south", "east", "west", "up", "down")) {
            boolean flat = face.equals("up") || face.equals("down");
            faces.append(faces.isEmpty() ? "" : ", ").append("\"").append(face).append("\": {\"uv\": [")
                    .append(flat ? "0, 0, 16, 13" : "0, 12, 16, 16").append("], \"texture\": \"#0\"}");
        }
        return "{\"from\": [" + x1 + ", " + y1 + ", " + z1 + "], \"to\": [" + x2 + ", " + y2 + ", " + z2 + "], \"faces\": {" + faces + "}}";
    }

    static void preview(List<BufferedImage> images, File file) throws Exception {
        int cell = 144, columns = 7;
        BufferedImage sheet = new BufferedImage(columns * cell, (images.size() + columns - 1) / columns * cell, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x8b8b8b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int i = 0; i < images.size(); i++) g.drawImage(images.get(i), i % columns * cell + 8, i / columns * cell + 8, 128, 128, null);
        ImageIO.write(sheet, "png", file);
    }

    static int rgb(String hex) {
        return 0xFF000000 | Integer.parseInt(hex, 16);
    }

    static void png(BufferedImage image, Path path) throws Exception {
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "png", path.toFile());
    }

    static void write(Path path, String text) throws Exception {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
