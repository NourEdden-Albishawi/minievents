package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;

import java.util.List;

/** The texts that don't belong to a boss, an item or the Shards Reactor. All of them are in messages.yml. */
public final class Texts {

    private Texts() {
    }

    /** What the Summoning Eye and its menu say. */
    public static class Summoning extends OkaeriConfig {
        @Comment("Sent to everyone. Placeholders: <player>, <boss>, <spawn>")
        public String summoned = "<gradient:#ff6b6b:#e8f4ff><bold>WORLD BOSS</bold></gradient> <dark_gray>» <yellow><player> <gray>awakened <boss> <gray>at <white><spawn></white>!";
        @CustomKey("already-running")
        @Comment("Placeholder in all of these: <boss>")
        public String alreadyRunning = "<red>Another boss is already awake. Wait until that fight is over.";
        @CustomKey("too-far")
        @Comment("only if max-distance is set in custom-items.yml. Placeholder: <distance>")
        public String tooFar = "<red>You must be within <white><distance></white> blocks of <boss><red>'s arena.";
        public String unavailable = "<boss> <red>can't be summoned right now.";
        @CustomKey("no-eye")
        public String noEye = "<red>You need a Summoning Eye for this.";
        @CustomKey("status-ready")
        @Comment("What <status> shows in the menu.")
        public String statusReady = "<green>Click to awaken it.";
        @CustomKey("status-running")
        public String statusRunning = "<red>Another boss is awake.";
        @CustomKey("status-unavailable")
        public String statusUnavailable = "<dark_gray>Not available.";
        @CustomKey("no-arena")
        @Comment("What <arena> shows if it has none.")
        public String noArena = "none";
    }

    /** What the placeholders show when there's no number. */
    public static class Placeholders extends OkaeriConfig {
        @Comment("while no boss is up, or nobody is on that place")
        public String none = "-";
        @CustomKey("if-true")
        public String yes = "true";
        @CustomKey("if-false")
        public String no = "false";
        @CustomKey("status-off")
        @Comment("%bosses_<boss>_status%")
        public String statusOff = "Off";
        @CustomKey("status-waiting")
        public String statusWaiting = "Waiting";
        @CustomKey("status-rising")
        public String statusRising = "Rising";
        @CustomKey("status-fighting")
        public String statusFighting = "Fighting";
        @Comment("%bosses_next% and %bosses_<boss>_next%, when it's due right now")
        public String now = "now";
        @CustomKey("time-format")
        @Comment("Placeholders: <d>, <h>, <m>, <s>. The first one is used from a day on, the second from an hour on, the third below.")
        public List<String> timeFormat = List.of("<d>d <h>h", "<h>h <m>m", "<m>m <s>s");
    }

    /** /boss. Every {@code <...>} that a message can use is in its default. */
    public static class Commands extends OkaeriConfig {
        public List<String> help = List.of(
                "<gray>Bosses <dark_gray>» <white>/boss start|stop|join <gray>\\<boss>",
                "<white>/boss setspawn|delspawn <gray>\\<boss> \\<name></gray>, spawns <gray>\\<boss></gray>, setwarp <gray>\\<boss> \\<spawn>",
                "<white>/boss setpoint <gray>\\<boss> \\<spawn> \\<kind></gray>, points <gray>\\<boss> \\<spawn></gray>, clearpoints <gray>\\<boss> \\<spawn> \\<kind|all>",
                "<white>/boss giveitem <gray>[\\<player> \\<item> [amount]]</gray>, pack, reload",
                "<gray>Bosses: <white><bosses>");
        @CustomKey("only-players")
        public String onlyPlayers = "<red>Only players can do this.";
        @CustomKey("unknown-boss")
        public String unknownBoss = "<red>Unknown boss <white><id></white>. Bosses: <white><bosses>";
        @CustomKey("unknown-spawn")
        public String unknownSpawn = "<red>Unknown spawn <white><spawn></white>. Check /boss spawns <id>.";

        public String started = "<green>The <name> is rising at <white><spawn></white>.";
        @CustomKey("started-random")
        public String startedRandom = "<green>The <name> is rising at a random spawn.";
        @CustomKey("module-off")
        public String moduleOff = "<red>The <name> is turned off. Turn it on in /minievent modules.";
        @CustomKey("already-running")
        public String alreadyRunning = "<red>A boss fight is already running. Only one boss can be up at a time.";
        @CustomKey("no-spawns")
        public String noSpawns = "<red>No spawns are set. Use /boss setspawn <id> \\<name>.";
        @CustomKey("world-missing")
        public String worldMissing = "<red>That spawn's world isn't loaded. Check the boss's file in the bosses folder.";
        public String stopped = "<yellow>The <name> was removed. No rewards were given.";
        @CustomKey("not-running")
        public String notRunning = "<red>No <name> fight is running.";

        @CustomKey("spawn-saved")
        public String spawnSaved = "<green><name> spawn <white><spawn></white> saved at your position.";
        @CustomKey("spawn-deleted")
        public String spawnDeleted = "<yellow><name> spawn <white><spawn></white> deleted.";
        @CustomKey("spawn-list")
        public String spawnList = "<gray><name> spawns (<white><count></white>):";
        @CustomKey("spawn-line")
        public String spawnLine = " <dark_gray>- <white><spawn></white> <gray>in <world> at <x>, <y>, <z> <dark_gray><points>";
        @CustomKey("spawn-list-empty")
        public String spawnListEmpty = "<red>No <name> spawns are set.";
        @CustomKey("warp-saved")
        public String warpSaved = "<green>/boss join now teleports players here for spawn <white><spawn></white>.";
        @CustomKey("wrong-world")
        public String wrongWorld = "<red>Stand in <white><world></white> (that spawn's world) to set its points.";

        @CustomKey("point-added")
        public String pointAdded = "<green>Added a <white><kind></white> point at <white><at></white> for <white><spawn></white> <gray>(<count> now).";
        @CustomKey("point-line")
        public String pointLine = "<gray><kind> points: <white><points>";
        @CustomKey("no-points")
        public String noPoints = "none (random)";
        @CustomKey("warp-line")
        public String warpLine = "<gray>Join warp: <white><warp>";
        @CustomKey("no-warp")
        public String noWarp = "the spawn itself";
        @CustomKey("points-cleared")
        public String pointsCleared = "<yellow>Cleared <white><kind></white> points for <white><spawn></white>. Random spots are used again.";
        @CustomKey("unknown-kind")
        public String unknownKind = "<red>Unknown kind <white><kind></white>. The <name> has: <white><kinds>";
        @CustomKey("no-kinds")
        public String noKinds = "none";

        @CustomKey("player-offline")
        public String playerOffline = "<red>Player <white><player></white> is not online.";
        @CustomKey("unknown-item")
        public String unknownItem = "<red>Unknown item <white><item></white>. Items: <white><items>";
        @CustomKey("item-given")
        public String itemGiven = "<green>Gave <white><amount>x <item></white> to <white><player></white>.";

        public String reloaded = "<green>Boss configs reloaded.";
        @CustomKey("reload-failed")
        public String reloadFailed = "<red>Reload failed, kept the old settings: <white><error>";
    }
}
