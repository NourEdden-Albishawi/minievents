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

        @Comment("The boss picks a random ready ability, uses it, waits gap-seconds, then picks again.")
        @Comment("message: sent to players near the boss when it starts. \"\" = none. <boss> works.")
        public Abilities abilities = new Abilities();

        @CustomKey("titan-awakening")
        @Comment("Super ability: fires once when the boss drops to health-percent.")
        @Comment("Roar (invulnerable) -> Magnetic Pull -> 3 Earthquakes -> Iron Rain + loot spawners -> enrage.")
        public Awakening awakening = new Awakening();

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

    public static class Abilities extends OkaeriConfig {
        @CustomKey("first-delay-seconds")
        @Comment("wait after spawning before the first ability")
        public int firstDelaySeconds = 5;

        @CustomKey("gap-seconds")
        @Comment("wait between one ability ending and the next one starting")
        public int gapSeconds = 4;

        @CustomKey("fighter-slaves")
        public FighterSlaves fighterSlaves = new FighterSlaves();

        public Earthquake earthquake = new Earthquake();

        @CustomKey("titanium-shell")
        public TitaniumShell titaniumShell = new TitaniumShell();

        @CustomKey("magnetic-pull")
        public MagneticPull magneticPull = new MagneticPull();

        @CustomKey("anchor-throw")
        public AnchorThrow anchorThrow = new AnchorThrow();
    }

    public static class FighterSlaves extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 45;
        public String message = "<boss> <gray>calls its <white>Fighter Slaves</white>!";

        @CustomKey("min-count")
        public int minCount = 8;
        @CustomKey("max-count")
        public int maxCount = 10;
        @CustomKey("max-alive")
        @Comment("never more than this many alive at once")
        public int maxAlive = 10;
        @CustomKey("spawn-radius")
        public double spawnRadius = 4;
        @Comment("normal iron golem is 100")
        public double health = 60;
        @CustomKey("attack-damage")
        public double attackDamage = 8;
        @CustomKey("target-range")
        public double targetRange = 20;
    }

    public static class Earthquake extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 15;
        public String message = "<boss> <gray>slams the ground. <red>Jump over the wave!";

        @CustomKey("windup-ticks")
        @Comment("the boss stands still this long before slamming")
        public int windupTicks = 20;
        @Comment("how far the wave travels")
        public double radius = 16;
        @Comment("how wide the wave is")
        public double width = 4;
        @Comment("blocks the wave moves each tick")
        public double speed = 0.5;
        public double damage = 10;
        @Comment("upward push when hit")
        public double knockup = 0.9;
        @CustomKey("min-rise")
        @Comment("how high the blocks fly, picked between min and max")
        public double minRise = 2.0;
        @CustomKey("max-rise")
        public double maxRise = 3.0;
    }

    public static class TitaniumShell extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 30;
        public String message = "<boss> <gray>hardens its titanium shell. <red>Stop hitting it!";

        @CustomKey("duration-seconds")
        public int durationSeconds = 6;
        @CustomKey("reflect-percent")
        @Comment("melee damage sent back to the attacker")
        public double reflectPercent = 50;
        @CustomKey("damage-taken-percent")
        @Comment("how much damage the boss still takes while hardened. Arrows always bounce off.")
        public double damageTakenPercent = 50;
    }

    public static class MagneticPull extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 25;
        public String message = "<boss> <gray>magnetizes! <red>Your armor pulls you in!";

        public double radius = 12;
        @CustomKey("windup-ticks")
        public int windupTicks = 20;
        @CustomKey("pull-ticks")
        public int pullTicks = 12;
        @Comment("pull speed")
        public double strength = 0.6;
        @CustomKey("armor-bonus-percent")
        @Comment("extra pull for each iron or netherite armor piece")
        public double armorBonusPercent = 15;
        @CustomKey("slam-radius")
        public double slamRadius = 4;
        @CustomKey("slam-damage")
        public double slamDamage = 8;
    }

    public static class AnchorThrow extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 20;
        public String message = "<boss> <gray>hurls its anchor at <white><player></white>!";

        @Comment("targets the top damager if they're this close, otherwise the farthest player in range")
        public double range = 30;
        @CustomKey("flight-ticks")
        public int flightTicks = 20;
        @CustomKey("arc-height")
        public double arcHeight = 6;
        @CustomKey("impact-radius")
        public double impactRadius = 3.5;
        public double damage = 12;
        @CustomKey("slowness-seconds")
        public int slownessSeconds = 3;
        @CustomKey("slowness-level")
        public int slownessLevel = 3;
        @CustomKey("stay-seconds")
        @Comment("how long it stays in the ground before being pulled back")
        public int staySeconds = 2;
        @CustomKey("retract-ticks")
        public int retractTicks = 10;
        @Comment("size of the thrown anchor")
        public double scale = 2.5;
    }

    public static class Awakening extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("health-percent")
        public double healthPercent = 30;

        public String message = "<dark_red><bold>!</bold></dark_red> <boss> <red>AWAKENS! <gray>Its titanium core is exposed...";

        @CustomKey("windup-ticks")
        @Comment("roar before the combo. The boss can't be damaged during it.")
        public int windupTicks = 60;

        @CustomKey("pull-radius")
        @Comment("the Magnetic Pull reaches this far (uses the rest of the magnetic-pull settings)")
        public double pullRadius = 24;

        @CustomKey("quake-radii")
        @Comment("one Earthquake per entry, each with this radius (uses the rest of the earthquake settings)")
        public List<Double> quakeRadii = List.of(10.0, 16.0, 22.0);

        @CustomKey("quake-windup-ticks")
        public int quakeWindupTicks = 10;

        @CustomKey("iron-rain")
        public IronRain ironRain = new IronRain();

        @CustomKey("loot-spawners")
        public LootSpawners lootSpawners = new LootSpawners();

        public Enrage enrage = new Enrage();
    }

    public static class IronRain extends OkaeriConfig {
        @CustomKey("duration-seconds")
        public int durationSeconds = 8;
        @CustomKey("interval-ticks")
        @Comment("how often a new anvil is aimed at every player in range")
        public int intervalTicks = 20;
        public double radius = 24;
        @CustomKey("warning-ticks")
        @Comment("the red circle shows this long before the anvil lands")
        public int warningTicks = 30;
        @CustomKey("hit-radius")
        public double hitRadius = 1.5;
        public double damage = 10;
        @CustomKey("drop-height")
        public double dropHeight = 12;
    }

    public static class LootSpawners extends OkaeriConfig {
        public boolean enabled = true;
        public String message = "<gray>Titanium spawners burst from the ground! <white>Mine them</white> <gray>if you dare...";

        @CustomKey("min-count")
        public int minCount = 2;
        @CustomKey("max-count")
        public int maxCount = 4;
        @CustomKey("min-distance")
        public double minDistance = 5;
        @CustomKey("max-distance")
        public double maxDistance = 9;

        @CustomKey("entity-type")
        @Comment("what the spawners spawn, like IRON_GOLEM")
        public String entityType = "IRON_GOLEM";

        @CustomKey("mining-fatigue-level")
        @Comment("given while a player is breaking one. 0 = off")
        public int miningFatigueLevel = 2;
        public boolean blindness = true;

        @CustomKey("drop-item")
        @Comment("drop the spawner item (with its mob type) when broken")
        public boolean dropItem = true;

        @CustomKey("break-commands")
        @Comment("console commands when one is broken, for spawner plugins. %player%, %type%")
        public List<String> breakCommands = List.of();

        @CustomKey("remove-after-minutes")
        @Comment("unbroken spawners disappear after this. 0 = they stay")
        public int removeAfterMinutes = 10;
    }

    public static class Enrage extends OkaeriConfig {
        public String message = "<boss> <red>is enraged! <gray>It attacks faster.";
        @CustomKey("cooldown-percent")
        @Comment("ability cooldowns become this percent of normal (70 = 30% shorter)")
        public double cooldownPercent = 70;
        @CustomKey("gap-percent")
        public double gapPercent = 70;
        @CustomKey("speed-multiplier")
        public double speedMultiplier = 1.25;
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
