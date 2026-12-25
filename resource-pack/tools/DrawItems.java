import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Writes the boss item textures (painted in ItemArt) and the item files of the resource pack.
 * Run from the resource-pack folder: java tools/DrawItems.java <folder with the vanilla assets/minecraft/items files> [preview.png]
 */
public class DrawItems {

    /** One of our items, and the normal item it is underneath. */
    record Item(String id, String vanilla) {}

    /** What the summoning menu shows for a boss, on the item that's its icon there without the pack. */
    record Face(String boss, String vanilla) {}

    static final List<Item> ITEMS = List.of(
            new Item("titans_heart", "beacon"),
            new Item("titanium_plating", "iron_ingot"),
            new Item("titanium_scrap", "iron_nugget"),
            new Item("summoning_eye", "ender_eye"),
            new Item("titan_helmet", "iron_helmet"),
            new Item("titan_chestplate", "iron_chestplate"),
            new Item("titan_leggings", "iron_leggings"),
            new Item("titan_boots", "iron_boots"),
            new Item("frost_ember", "blaze_powder"),
            new Item("frozen_core", "heart_of_the_sea"),
            new Item("frost_shard", "prismarine_shard"),
            new Item("frost_lantern", "soul_lantern"),
            new Item("bloodstone", "redstone_block"),
            new Item("blood_shard", "redstone"),
            new Item("reavers_whetstone", "flint"),
            new Item("beast_heart", "resin_clump"),
            new Item("thick_hide", "leather"),
            new Item("hunters_charm", "rabbit_foot"),
            new Item("beast_whistle", "goat_horn"));

    static final List<Face> FACES = List.of(
            new Face("titan", "iron_block"),
            new Face("frost_warden", "packed_ice"),
            new Face("blood_reaver", "netherite_axe"),
            new Face("beastmaster", "saddle"));

    /** What the Summoning Eye was called before. It's still a heavy core underneath, and one with an old name may look like it. */
    static final List<String> OLD_EYES = List.of("boss_summoning_core", "titan_summoning_core");

    public static void main(String[] args) throws Exception {
        Path vanilla = Path.of(args[0]), assets = Path.of("pack", "assets");
        Map<String, String> files = new TreeMap<>();
        List<BufferedImage> sheet = new ArrayList<>();
        for (Item item : ITEMS) {
            sheet.add(save(assets, item.id, ItemArt.draw(ItemArt.ITEMS.get(item.id)).image()));
            String otherwise = files.containsKey(item.vanilla) ? files.get(item.vanilla) : untagged(vanilla, item.vanilla);
            files.put(item.vanilla, when("jfg:item_id", item.id, flat(item.id), otherwise));
        }
        String core = when("jfg:item_id", "summoning_eye", flat("summoning_eye"), untagged(vanilla, "heavy_core"));
        for (String id : OLD_EYES) core = when("jfg:item_id", id, flat("summoning_eye"), core);
        files.put("heavy_core", core);
        for (Face face : FACES) {
            sheet.add(save(assets, "menu/" + face.boss, ItemArt.draw(ItemArt.FACES.get(face.boss)).image()));
            // BuildModels writes the axe, because it's also the one that the Blood Reaver throws.
            if (!face.vanilla.equals("netherite_axe")) files.putIfAbsent(face.vanilla, untagged(vanilla, face.vanilla));
        }
        for (Map.Entry<String, String> file : files.entrySet()) {
            write(assets.resolve("minecraft/items/" + file.getKey() + ".json"), "{\"model\": " + file.getValue() + "}\n");
        }
        if (args.length > 1) preview(sheet, new File(args[1]));
        System.out.println(ITEMS.size() + " items, " + FACES.size() + " faces");
    }

    static BufferedImage save(Path assets, String name, BufferedImage image) throws Exception {
        png(image, assets.resolve("jfg/textures/item/" + name + ".png"));
        write(assets.resolve("jfg/models/item/" + name + ".json"),
                "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"jfg:item/" + name + "\"}}\n");
        return image;
    }

    static String flat(String name) {
        return "{\"type\": \"minecraft:model\", \"model\": \"jfg:item/" + name + "\"}";
    }

    /** Only stacks that the plugin tagged like this get the model. */
    static String when(String key, String value, String then, String otherwise) {
        return "{\"type\": \"minecraft:condition\", \"property\": \"minecraft:component\", \"predicate\": \"minecraft:custom_data\", "
                + "\"value\": {\"PublicBukkitValues\": {\"" + key + "\": \"" + value + "\"}},\n\"on_true\": " + then + ",\n\"on_false\": " + otherwise + "}";
    }

    /** An item that isn't a boss item: the boss's face on its button in the summoning menu, and the normal look everywhere else. */
    static String untagged(Path vanilla, String item) throws Exception {
        String model = vanillaModel(vanilla, item);
        for (Face face : FACES) {
            if (face.vanilla.equals(item)) model = when("bosses:menu_icon", face.boss, flat("menu/" + face.boss), model);
        }
        return model;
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

    static void preview(List<BufferedImage> images, File file) throws Exception {
        int cell = 176, columns = 6;
        BufferedImage sheet = new BufferedImage(columns * cell, (images.size() + columns - 1) / columns * cell, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x8b8b8b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int i = 0; i < images.size(); i++) g.drawImage(images.get(i), i % columns * cell + 8, i / columns * cell + 8, 160, 160, null);
        ImageIO.write(sheet, "png", file);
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
