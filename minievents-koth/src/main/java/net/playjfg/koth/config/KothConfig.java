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




}
