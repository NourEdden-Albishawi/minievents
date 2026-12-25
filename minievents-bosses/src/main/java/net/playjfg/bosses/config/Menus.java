package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Include;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The menus section of config.yml. */
public class Menus extends OkaeriConfig {

    @CustomKey("boss-summoning")
    @Comment("Opened by right-clicking a Summoning Eye.")
    public BossSummoning bossSummoning = new BossSummoning();

    @CustomKey("boss-items")
    @Comment("Opened by /boss giveitem.")
    public BossItems bossItems = new BossItems();

    @CustomKey("shards-reactor")
    @Comment("Opened by right-clicking a placed Shards Reactor. <owner>, <rate>, <stored> and <max> work in all its texts.")
    public Reactor shardsReactor = new Reactor();

    /** What every menu has. */
    public interface Menu {
        String title();
        int rows();
        String filler();

        default int size() {
            return Math.clamp(rows(), 1, 6) * 9;
        }
    }

    public static class Icon extends OkaeriConfig {
        public String icon = "STONE";
        @CustomKey("item-model")
        @Comment("Resource pack item model. \"\" = the icon's normal look")
        public String itemModel = "";
        public String name = "";
        public List<String> lore = List.of();
        public boolean glow = false;

        public Icon() {
        }

        Icon(String icon, String itemModel, String name, List<String> lore) {
            this.icon = icon;
            this.itemModel = itemModel;
            this.name = name;
            this.lore = lore;
        }
    }

    @Include(Icon.class)
    public static class Button extends Icon {
        @Comment("-1 = not shown")
        public int slot = -1;

        public Button() {
        }

        Button(int slot, String icon, String itemModel, String name, List<String> lore) {
            super(icon, itemModel, name, lore);
            this.slot = slot;
        }
    }

    public static class BossSummoning extends OkaeriConfig implements Menu {
        public String title = "<dark_gray>Choose a boss to awaken";
        @Comment("1 to 6 rows of 9 slots. The first slot is 0, the last one of row 3 is 26.")
        public int rows = 3;
        @Comment("fills the empty slots. \"\" = nothing")
        public String filler = "GRAY_STAINED_GLASS_PANE";
        @Comment({"One button per boss id. Placeholders: <boss>, <health>, <arena> (where it will rise), <next> (time until its next",
                "scheduled run) and <status> (its texts are in messages.yml, under summoning).",
                "Players with the resource pack see the boss's face instead of the default icon. An icon you change stays yours."})
        public Map<String, Button> bosses = defaultBosses();

        @Override public String title() { return title; }
        @Override public int rows() { return rows; }
        @Override public String filler() { return filler; }

        /** Also used for a boss that's missing in the file, so a new one doesn't stay hidden. */
        public static Map<String, Button> defaultBosses() {
            Map<String, Button> bosses = new LinkedHashMap<>();
            bosses.put("titan", button(10, "IRON_BLOCK", "", "<gray>Solid titanium. It reflects its own strength."));
            bosses.put("frost_warden", button(12, "PACKED_ICE", "", "<gray>Slow and freezing. Stay near fire."));
            bosses.put("blood_reaver", button(14, "NETHERITE_AXE", "", "<gray>Every hit he lands makes him faster."));
            bosses.put("beastmaster", button(16, "SADDLE", "", "<gray>He rides a War Beast. Bring both down."));
            return bosses;
        }

        private static Button button(int slot, String icon, String itemModel, String about) {
            return new Button(slot, icon, itemModel, "<boss>", List.of(about, "", "<gray>Health: <red>❤ <white><health>",
                    "<gray>Arena: <white><arena>", "", "<status>"));
        }
    }

    public static class BossItems extends OkaeriConfig implements Menu {
        public String title = "<dark_gray>Boss items";
        public int rows = 5;
        public String filler = "";
        @Comment("item id: slot. Leave one out to hide it.")
        public Map<String, Integer> slots = defaultSlots();
        @Comment("added under each item's own lore. Placeholders: <id>, <stack>")
        public List<String> lore = List.of("", "<yellow>Click to get one.");
        @CustomKey("stack-lore")
        @Comment("also added if the item stacks")
        public List<String> stackLore = List.of("<yellow>Shift-click for <stack>.");
        @CustomKey("last-lore")
        public List<String> lastLore = List.of("<dark_gray>For commands: <id>");

        @Override public String title() { return title; }
        @Override public int rows() { return rows; }
        @Override public String filler() { return filler; }

        private static Map<String, Integer> defaultSlots() {
            Map<String, Integer> slots = new LinkedHashMap<>();
            List<List<String>> rows = List.of(
                    List.of("titans_heart", "titanium_scrap", "titan_chestplate", "titanium_plating", "titanium_banner_hat"),
                    List.of("frozen_core", "frost_shard", "titan_helmet", "frost_ember", "frost_lantern"),
                    List.of("bloodstone", "blood_shard", "titan_leggings", "reavers_whetstone"),
                    List.of("beast_heart", "thick_hide", "titan_boots", "hunters_charm", "beast_whistle"),
                    List.of("summoning_eye", "titan_stand"));
            for (int row = 0; row < rows.size(); row++) {
                for (int column = 0; column < rows.get(row).size(); column++) slots.put(rows.get(row).get(column), row * 9 + column);
            }
            return slots;
        }
    }

    public static class Reactor extends OkaeriConfig implements Menu {
        public String title = "<dark_gray>Shards Reactor";
        public int rows = 3;
        public String filler = "GRAY_STAINED_GLASS_PANE";
        public Button collect = new Button(15, "AMETHYST_SHARD", "", "<aqua><bold>Collect shards</bold>",
                List.of("<gray>Stored: <white><stored></white>/<max>", "<gray>Makes: <aqua><rate></aqua>/min", "", "<yellow>Click to collect."));

        @CustomKey("pick-up")
        public Button pickUp = new Button(26, "CHEST", "", "<gold><bold>Pick up the reactor</bold>",
                List.of("<gray>Gives you the reactor and its armor,", "<gray>and pays out the stored shards.", "", "<yellow>Click to pick it up."));

        @CustomKey("armor-slots")
        @Comment("where each armor piece goes")
        public ArmorSlots armorSlots = new ArmorSlots();

        @Comment("An armor place with nothing in it. Also: <item> = the piece that goes there, <boss> = whose it is, <bonus> = shards per minute")
        public Icon empty = new Icon("LIGHT_GRAY_STAINED_GLASS_PANE", "", "<gray>Empty: <item>",
                List.of("<gray>Adds <aqua>+<bonus></aqua> shards/min.", "<gray>Comes from the <boss><gray>.", "",
                        "<yellow>Shift-click the piece in your inventory,", "<yellow>or put it here."));

        @CustomKey("filled-lore")
        @Comment("added under the lore of a piece that is in the reactor")
        public List<String> filledLore = List.of("", "<yellow>Click to take it out.");

        @Override public String title() { return title; }
        @Override public int rows() { return rows; }
        @Override public String filler() { return filler; }
    }

    public static class ArmorSlots extends OkaeriConfig {
        public int helmet = 10;
        public int chestplate = 11;
        public int leggings = 12;
        public int boots = 13;
    }
}
