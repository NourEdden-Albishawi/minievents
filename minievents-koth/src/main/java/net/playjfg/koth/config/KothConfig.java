package net.playjfg.koth.config;


import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Header;
import org.bukkit.util.BoundingBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Header("King of the Hill. Times are in seconds unless the name says otherwise.")
public class KothConfig extends OkaeriConfig {

    @Comment("How the event runs.")
    public Schedule schedule = new Schedule();

    public Game game = new Game();

    @Comment("The arenas. When the scheduler starts KoTH, one configured arena is chosen at random.")
    @Comment("Set an arena in-game with /koth pos1, /koth pos2, /koth setzone <arena>.")
    public Map<String, Arena> arenas = defaultArenas();

    @Comment("Commands run from console. %player% = the winner's name.")
    public Rewards rewards = new Rewards();

    @Comment("MiniMessage format. Set a message list to [] to turn it off.")
    @Comment("Placeholders: <hill>, <player>, <time>, <place>, <left>")
    public Messages messages = new Messages();

    public static class Schedule extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("every-hours")
        @Comment("starts every 4 hours")
        public int everyHours = 4;

        @CustomKey("min-players")
        @Comment("skipped if fewer players are online")
        public int minPlayers = 10;
    }

    public static class Game extends OkaeriConfig {
        @CustomKey("capture-seconds")
        @Comment("first to this much total time on the hill wins right away")
        public int captureSeconds = 180;

        @CustomKey("max-minutes")
        @Comment("ends after this, and the top 3 by time win")
        public int maxMinutes = 15;

        @CustomKey("bar-radius")
        @Comment("players this close to the hill see the boss bar")
        public int barRadius = 64;

        public int maxSeconds() {
            return Math.max(1, maxMinutes) * 60;
        }
    }

    public static class Arena extends OkaeriConfig {
        public String name = "<gold>Hill";
        public String world = "world";
        public String pos1 = "0,64,0";
        public String pos2 = "10,74,10";

        public Arena() {
        }

        public Arena(String name, String world, String pos1, String pos2) {
            this.name = name;
            this.world = world;
            this.pos1 = pos1;
            this.pos2 = pos2;
        }

        public BoundingBox toBoundingBox() {
            int[] a = readBlock(pos1);
            int[] b = readBlock(pos2);

            return new BoundingBox(
                    Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                    Math.max(a[0], b[0]) + 1, Math.max(a[1], b[1]) + 1, Math.max(a[2], b[2]) + 1
                    // +1 on the max side, because a block at x=10 reaches to 11.
            );
        }

        private static int[] readBlock(String raw) {
            String[] parts = raw.split(",");
            if (parts.length != 3) {
                throw new IllegalArgumentException("Zone position must look like \"x,y,z\", got: " + raw);
            }
            return new int[]{
                    Integer.parseInt(parts[0].trim()),
                    Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim())
            };
        }
    }

    public static class Rewards extends OkaeriConfig {
        public List<String> first = List.of("eco give %player% 10000");
        public List<String> second = List.of("eco give %player% 5000");
        public List<String> third = List.of("eco give %player% 2500");

        public List<String> forPlace(int index) {
            return switch (index) {
                case 0 -> first;
                case 1 -> second;
                case 2 -> third;
                default -> List.of();
            };
        }
    }

    public static class Messages extends OkaeriConfig {
        public List<String> start = List.of(
                "",
                "<gold><bold>KOTH</bold> <yellow>The hill <hill><yellow> is open!",
                "<gray>First to <white>3:00 <gray>wins.",
                ""
        );

        @CustomKey("new-holder")
        public List<String> newHolder = List.of(
                "<gold>KOTH <gray>» <yellow><player> <gray>now holds <hill><gray>."
        );

        public List<String> captured = List.of(
                "",
                "<gold>KOTH <gray>» <yellow><player> <green>captured <hill><green>!",
                ""
        );

        public List<String> timeout = List.of(
                "<gold>KOTH <gray>» <gray>Time is up!"
        );

        @CustomKey("no-winners")
        public List<String> noWinners = List.of(
                "<gold>KOTH <gray>» <red>Nobody entered the hill. No winners."
        );

        @CustomKey("winner-line")
        public String winnerLine = "<gold>#<place> <yellow><player> <gray>- <white><time>";

        public String bar = "<gold><hill> <gray>| <yellow><player> <white><time> <gray>| Ends in <white><left>";

        @CustomKey("bar-empty")
        public String barEmpty = "<gold><hill> <gray>| <red>Nobody is holding <gray>| Ends in <white><left>";
    }

    /**
     * Picks a random arena when the scheduler triggers an event.
     */
    public Map.Entry<String, Arena> pickRandomArena() {
        if (arenas == null || arenas.isEmpty()) {
            throw new IllegalStateException("No KoTH arenas are configured!");
        }
        var entries = List.copyOf(arenas.entrySet());
        return entries.get(ThreadLocalRandom.current().nextInt(entries.size()));
    }

    private static Map<String, Arena> defaultArenas() {
        Map<String, Arena> defaults = new LinkedHashMap<>();
        defaults.put("hill", new Arena("<gold>Hill", "world", "0,64,0", "10,74,10"));
        defaults.put("volcano", new Arena("<red>Volcano", "world", "200,70,-150", "215,82,-135"));
        return defaults;
    }
    public Display display = new Display();

    public static class Display extends OkaeriConfig {
        public boolean enabled = true;

        @Comment("Thickness of each floor wave line in blocks.")
        public float lineWidth = 0.15f;

        @Comment("Number of inward-moving floor wave rings.")
        public int waveRings = 3;

        @Comment("Ticks per animation step (lower = smoother/faster wave). 5 ticks = 0.25s.")
        public int stepTicks = 5;

        @Comment("Height of the translucent outer border wall in blocks.")
        public float wallHeight = 0.50f;

        @Comment("Opacity of the lower and upper wall bands (0 = invisible, 255 = solid).")
        public int wallBottomAlpha = 185;
        public int wallTopAlpha = 75;

        @Comment("Hex color for the outer wall when unclaimed vs held.")
        public String unclaimedWallColor = "#9B30FF"; // Purple like your preview
        public String heldWallColor = "#FFD700";      // Gold when held

        @Comment("Primary and secondary block materials for the floor waves when unclaimed.")
        public List<String> unclaimedBlocks = List.of("PURPLE_CONCRETE", "WHITE_CONCRETE");

        @Comment("Primary and secondary block materials for the floor waves when held.")
        public List<String> heldBlocks = List.of("YELLOW_CONCRETE", "WHITE_CONCRETE");
    }

    @Comment("Custom KoTH items. Names and lore are MiniMessage. glow = enchantment shine.")
    @Comment("Lore placeholders: conqueror-ration <charges>, koth-trophy <player> <hill> <date>")
    public Items items = new Items();

    @CustomKey("item-options")
    @Comment("How the custom items behave.")
    public ItemOptions itemOptions = new ItemOptions();

    @Comment("Turn each crafting table recipe on or off.")
    public Recipes recipes = new Recipes();

    @CustomKey("item-messages")
    @Comment("Item messages. MiniMessage, empty = don't send.")
    @Comment("Placeholders: <player>, <hill>, <duration>, <seconds>, <charges>")
    public ItemMessages itemMessages = new ItemMessages();

    public static class ItemSettings extends OkaeriConfig {
        public String material = "STONE";

        @CustomKey("display-name")
        public String displayName = "<white>Item";

        public List<String> lore = List.of();
        public boolean glow = true;

        public ItemSettings() {
        }

        public ItemSettings(String material, String displayName, List<String> lore, boolean glow) {
            this.material = material;
            this.displayName = displayName;
            this.lore = lore;
            this.glow = glow;
        }
    }

    public static class Items extends OkaeriConfig {
        @CustomKey("koth-shard")
        public ItemSettings kothShard = new ItemSettings("PRISMARINE_SHARD", "<aqua>KoTH Shard",
                List.of("<gray>Earned on the hill.", "<gray>Craft it into KoTH gear."), true);

        @CustomKey("koth-summoner")
        public ItemSettings kothSummoner = new ItemSettings("BLAZE_POWDER", "<gold>KoTH Summoner",
                List.of("<gray>Right-click to pick a hill", "<gray>and start KoTH right now."), true);

        @CustomKey("koth-anchor")
        public ItemSettings kothAnchor = new ItemSettings("RESPAWN_ANCHOR", "<dark_purple>KoTH Anchor",
                List.of("<gray>A forging core used", "<gray>to upgrade special tools."), true);

        @CustomKey("repair-rune")
        public ItemSettings repairRune = new ItemSettings("NAUTILUS_SHELL", "<green>Repair Rune",
                List.of("<gray>Drop it on a damaged item", "<gray>to restore <white>50% <gray>durability."), true);

        @CustomKey("conqueror-ration")
        public ItemSettings conquerorRation = new ItemSettings("GOLDEN_CARROT", "<yellow>Conqueror's Ration",
                List.of("<gray>Right-click for Saturation and Speed.", "<gray>Charges: <white><charges>"), true);

        @CustomKey("soulbound-sigil")
        public ItemSettings soulboundSigil = new ItemSettings("ECHO_SHARD", "<light_purple>Soulbound Sigil",
                List.of("<gray>Drop it on gear to keep", "<gray>that item through <white>1 death<gray>."), true);

        public ItemSettings hillflare = new ItemSettings("FIREWORK_ROCKET", "<red>Hillflare",
                List.of("<gray>Right-click to light up the sky", "<gray>and challenge the hill."), true);

        @CustomKey("bounty-horn")
        public ItemSettings bountyHorn = new ItemSettings("GOAT_HORN", "<gold>Bounty Horn",
                List.of("<gray>Right-click for server-wide", "<green>2x mob and crop drops<gray>."), true);

        @CustomKey("koth-trophy")
        public ItemSettings kothTrophy = new ItemSettings("PLAYER_HEAD", "<gold>Royal Hill Trophy",
                List.of("<gray>Winner: <yellow><player>", "<gray>Hill: <hill>", "<gray>Date: <white><date>"), true);
    }

    public static class ItemOptions extends OkaeriConfig {
        @CustomKey("ration-charges")
        public int rationCharges = 3;

        @CustomKey("ration-cooldown-seconds")
        public int rationCooldownSeconds = 10;

        @CustomKey("ration-saturation-seconds")
        public int rationSaturationSeconds = 5;

        @CustomKey("ration-speed-seconds")
        public int rationSpeedSeconds = 45;

        @CustomKey("hillflare-cooldown-seconds")
        public int hillflareCooldownSeconds = 30;

        @CustomKey("bounty-horn-minutes")
        @Comment("how long 2x mob and crop drops last. Only one horn can be active at a time.")
        public int bountyHornMinutes = 15;

        @CustomKey("bounty-skip-spawner-mobs")
        @Comment("mobs from spawners don't get 2x drops")
        public boolean bountySkipSpawnerMobs = true;

        @CustomKey("soulbound-lore")
        @Comment("added to an item's lore while it is soulbound")
        public String soulboundLore = "<light_purple>✦ Soulbound (1 Death)";

        @CustomKey("summoner-menu-title")
        public String summonerMenuTitle = "<dark_gray>Summon KoTH";

        @CustomKey("summoner-menu-icon")
        public String summonerMenuIcon = "BEACON";

        @CustomKey("trophy-date-format")
        public String trophyDateFormat = "yyyy-MM-dd";

        @CustomKey("trophy-default-hill")
        @Comment("used for <hill> when /koth giveitem gets no arena")
        public String trophyDefaultHill = "<gold>The Hill";
    }

    public static class Recipes extends OkaeriConfig {
        public boolean hillflare = true;

        @CustomKey("conqueror-ration")
        public boolean conquerorRation = true;

        @CustomKey("koth-summoner")
        public boolean kothSummoner = true;

        @CustomKey("soulbound-sigil")
        public boolean soulboundSigil = true;

        @CustomKey("koth-anchor")
        public boolean kothAnchor = true;
    }

    public static class ItemMessages extends OkaeriConfig {
        public String summoned = "<gold>KOTH <gray>» <yellow><player> <gray>summoned KoTH at <hill><gray>!";

        @CustomKey("summon-already-running")
        public String summonAlreadyRunning = "<red>A KoTH game is already running. Your Summoner was kept.";

        @CustomKey("summon-module-off")
        public String summonModuleOff = "<red>KoTH is turned off right now. Your Summoner was kept.";

        @CustomKey("summon-failed")
        public String summonFailed = "<red>That hill can't be used right now. Your Summoner was kept.";

        @CustomKey("summon-no-arenas")
        public String summonNoArenas = "<red>There are no hills to summon.";

        public String hillflare = "<gold>KOTH <gray>» <yellow><player> <gray>fired a <gold>Hillflare <gray>to challenge the hill!";

        @CustomKey("bounty-horn")
        public String bountyHorn = "<gold>KOTH <gray>» <yellow><player> <gray>blew a <gold>Bounty Horn<gray>! <green>2x Mob & Crop Drops active for <duration>!";

        @CustomKey("bounty-horn-active")
        public String bountyHornActive = "<red>A Bounty Horn is already active for <white><duration><red>.";

        @CustomKey("bounty-horn-ended")
        public String bountyHornEnded = "<gold>KOTH <gray>» <gray>The Bounty Horn has faded. Drops are back to normal.";

        @CustomKey("ration-used")
        public String rationUsed = "<yellow>You ate a Conqueror's Ration. <gray>Charges left: <white><charges>";

        public String cooldown = "<red>Wait <white><seconds>s <red>before using that again.";

        @CustomKey("rune-applied")
        public String runeApplied = "<green>Your item was repaired.";

        @CustomKey("rune-full")
        public String runeFull = "<red>That item is already at full durability.";

        @CustomKey("sigil-applied")
        public String sigilApplied = "<light_purple>Your item is now Soulbound for 1 death.";

        @CustomKey("sigil-already")
        public String sigilAlready = "<red>That item is already Soulbound.";

        @CustomKey("soulbound-saved")
        public String soulboundSaved = "<light_purple>Your Soulbound Sigil shattered to save your item!";
    }
}
