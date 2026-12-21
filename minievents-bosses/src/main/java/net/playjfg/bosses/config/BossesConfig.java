package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Header;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Header("MiniEvents bosses. Times are in seconds unless the name says otherwise.")
public class BossesConfig extends OkaeriConfig {

    @Comment("The Titan: a boss made of solid titanium that reflects its own strength.")
    public Titan titan = new Titan();

    public static class Titan extends OkaeriConfig {

        @Comment("How the event runs.")
        public Schedule schedule = new Schedule();

        public Boss boss = new Boss();

        @Comment("Where the Titan can spawn. The scheduler goes through them in order.")
        @Comment("Add one in-game with /titan setspawn <name>.")
        public Map<String, SpawnPoint> spawns = defaultSpawns();

        @Comment("Top 3 by damage. Commands run from console.")
        @Comment("%player% = the player's name, %damage% = how much damage they did.")
        public Rewards rewards = new Rewards();

        @CustomKey("titan-anchor")
        @Comment("Non-craftable item used to upgrade power tools. Tagged jfg:item_id = titan_anchor.")
        public ItemSettings titanAnchor = new ItemSettings();

        @Comment("MiniMessage format. Set a message list to [] to turn it off.")
        @Comment("Placeholders: <boss>, <spawn>, <x>, <y>, <z>, <player>, <place>, <damage>")
        public Messages messages = new Messages();
    }

    public static class Schedule extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("every-hours")
        public int everyHours = 6;

        @CustomKey("min-players")
        @Comment("skipped if fewer players are online")
        public int minPlayers = 10;
    }

    public static class Boss extends OkaeriConfig {
        @Comment("Shown above the boss and on the boss bar.")
        public String name = "<gradient:#8e9aa6:#e8f4ff><bold>Titan</bold></gradient>";

        @Comment("The boss's real health. It is tracked by the plugin, so the 2048 cap does not apply.")
        public double health = 5000;

        @Comment("How big the Titan is. 1.0 is a normal iron golem.")
        public double scale = 2.0;

        @CustomKey("attack-damage")
        public double attackDamage = 18;

        @CustomKey("movement-speed")
        @Comment("normal iron golem is 0.25")
        public double movementSpeed = 0.28;

        @CustomKey("target-range")
        @Comment("chases the closest player within this many blocks")
        public double targetRange = 24;

        @CustomKey("leash-radius")
        @Comment("teleported back to its spawn if it wanders farther than this")
        public double leashRadius = 30;

        @CustomKey("max-minutes")
        @Comment("if it isn't killed in time it escapes and no one gets rewards")
        public int maxMinutes = 20;

        @CustomKey("bar-radius")
        @Comment("players this close to the boss see the boss bar")
        public int barRadius = 64;

        public int maxSeconds() {
            return Math.max(1, maxMinutes) * 60;
        }
    }

    public static class SpawnPoint extends OkaeriConfig {
        public String world = "world";
        public double x = 0.5;
        public double y = 64;
        public double z = 0.5;

        public SpawnPoint() {
        }

        public SpawnPoint(String world, double x, double y, double z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        /** Null if the world isn't loaded. */
        public @Nullable Location toLocation() {
            World loaded = Bukkit.getWorld(world);
            return loaded == null ? null : new Location(loaded, x, y, z);
        }
    }

    public static class Rewards extends OkaeriConfig {
        @Comment("Replace these with your crate plugin's key commands.")
        public List<String> first = List.of("crate key give %player% boss 2");
        public List<String> second = List.of("crate key give %player% boss 1", "crate key give %player% prime 1");
        public List<String> third = List.of("crate key give %player% boss 1");

        @CustomKey("anchor-chance")
        @Comment("Chance (0.0 to 1.0) for 1st, 2nd and 3rd place to also get a Titan Anchor.")
        public List<Double> anchorChance = List.of(1.0, 0.25, 0.25);

        public List<String> forPlace(int index) {
            return switch (index) {
                case 0 -> first;
                case 1 -> second;
                case 2 -> third;
                default -> List.of();
            };
        }

        public double anchorChanceFor(int index) {
            if (anchorChance == null || index < 0 || index >= anchorChance.size()) return 0;
            Double chance = anchorChance.get(index);
            return chance == null ? 0 : Math.clamp(chance, 0.0, 1.0);
        }
    }

    public static class ItemSettings extends OkaeriConfig {
        @Comment("If this isn't a valid item, BEACON is used.")
        public String material = "BEACON";

        @CustomKey("display-name")
        public String displayName = "<gradient:#8e9aa6:#e8f4ff><bold>Titan Anchor</bold></gradient>";

        public List<String> lore = List.of(
                "<gray>Forged from the Titan's titanium core.",
                "<gray>Used to upgrade <white>power tools<gray>.",
                "",
                "<dark_gray>Cannot be crafted or placed."
        );

        public boolean glow = true;

        @CustomKey("item-model")
        @Comment("Resource pack item model, like \"jfg:titan_anchor\". Leave empty to keep the normal look.")
        public String itemModel = "";
    }

    public static class Messages extends OkaeriConfig {
        public List<String> start = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>has risen at <white><spawn></white> <gray>(<white><x>, <y>, <z></white>)!",
                "<gray>Deal the most damage to earn <yellow>Boss Keys</yellow> and a <white>Titan Anchor</white>.",
                ""
        );

        public List<String> killed = List.of(
                "",
                "<boss> <gray>has been destroyed!"
        );

        @CustomKey("winner-line")
        public String winnerLine = "<gray>#<place> <yellow><player> <gray>- <white><damage> <gray>damage";

        public List<String> escaped = List.of(
                "<boss> <gray>grew bored and sank back into the earth. No rewards were given."
        );

        @CustomKey("anchor-received")
        public List<String> anchorReceived = List.of(
                "<gray>You received a <white>Titan Anchor</white>!"
        );

        @CustomKey("cannot-place")
        public String cannotPlace = "<red>The Titan Anchor can't be placed.";

        @Comment("Placeholders: <boss>, <health>, <max>, <left>")
        public String bar = "<boss> <gray>| <red><health></red><gray>/<white><max> <gray>| <white><left>";
    }

    private static Map<String, SpawnPoint> defaultSpawns() {
        Map<String, SpawnPoint> defaults = new LinkedHashMap<>();
        defaults.put("spawn", new SpawnPoint("world", 0.5, 64, 0.5));
        return defaults;
    }
}
