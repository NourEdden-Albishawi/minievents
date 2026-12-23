package net.playjfg.bosses.config;

import net.playjfg.bosses.core.BossSettings;
import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Exclude;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Header;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** All settings. Each boss is saved in its own file, see {@link ConfigFiles}. */
@Header("MiniEvents bosses: settings for all of them. Each boss, with its items, has its own file in the bosses folder.")
@Header("Changes apply on /boss reload.")
public class BossesConfig extends OkaeriConfig {

    @Exclude
    public Titan titan = new Titan();
    @Exclude
    public FrostWarden frostWarden = new FrostWarden();
    @Exclude
    public BloodReaver bloodReaver = new BloodReaver();
    @Exclude
    public Beastmaster beastmaster = new Beastmaster();

    @CustomKey("resource-pack")
    @Comment("The optional boss resource pack. Players turn it on or off for themselves with /boss pack.")
    @Comment("Without it everything keeps its normal look, so nobody needs it.")
    public ResourcePack resourcePack = new ResourcePack();

    public static class ResourcePack extends OkaeriConfig {
        @Comment("Direct download link to the pack's zip. \"\" = off.")
        public String url = "";
        @Comment("SHA-1 of the zip. Change it with every new version, or players keep the old one.")
        public String sha1 = "";
        @CustomKey("boss-models")
        @Comment("Animated 3D bosses for players with the pack. false = they see the normal mobs too, only the items change.")
        public boolean bossModels = true;
        @Comment("plain text shown in Minecraft's own download question. \"\" = none")
        public String prompt = "Custom looks for the world bosses and their items. Optional!";
        @CustomKey("offer-once")
        @Comment("sent one time to each player when they join. \"\" = never")
        public String offerOnce = "<gray>This server has an <white>optional</white> boss resource pack. <click:run_command:'/boss pack'><hover:show_text:'<gray>Click to turn it on'><green><bold>[TURN ON]</bold></green></hover></click> <dark_gray>(/boss pack)";
        @CustomKey("loaded-message")
        public String loadedMessage = "<green>Boss resource pack is on. <gray>Use <white>/boss pack</white> to turn it off.";
        @CustomKey("disabled-message")
        public String disabledMessage = "<gray>Boss resource pack is off. <gray>Use <white>/boss pack</white> to turn it on again.";
        @CustomKey("declined-message")
        public String declinedMessage = "<gray>Boss resource pack declined. If Minecraft never asked you, set <white>Server Resource Packs</white> to <white>Prompt</white> for this server in your server list, then use <white>/boss pack</white>.";
        @CustomKey("failed-message")
        public String failedMessage = "<red>The boss resource pack couldn't be loaded.";
        @CustomKey("unavailable-message")
        public String unavailableMessage = "<red>The boss resource pack isn't available yet.";
    }

    /**
     * The Titan Stand is called Titan Reactor now. Texts saved by an older version get the new name once; anything
     * else in them stays as it is. The item id is still titan_stand.
     *
     * @return true if the config has to be saved
     */
    public boolean renameTitanStand() {
        if (titan.settingsVersion >= 2) return false;
        titan.settingsVersion = 2;
        Items items = titan.items;
        for (ItemSettings item : List.of(items.titanStand, items.titanHelmet, items.titanChestplate, items.titanLeggings,
                items.titanBoots, frostWarden.items.coolantCell)) {
            item.displayName = renamed(item.displayName);
            item.lore = item.lore.stream().map(BossesConfig::renamed).toList();
        }
        Generator generator = items.generator;
        generator.nameTag = renamed(generator.nameTag);
        generator.collected = renamed(generator.collected);
        generator.nothingStored = renamed(generator.nothingStored);
        generator.notOwner = renamed(generator.notOwner);
        generator.placed = renamed(generator.placed);
        Coolant coolant = frostWarden.items.coolant;
        coolant.installed = renamed(coolant.installed);
        coolant.alreadyInstalled = renamed(coolant.alreadyInstalled);
        return true;
    }

    private static String renamed(String text) {
        return text == null ? null : text.replace("Titan Stand", "Titan Reactor");
    }

    @Header("The Titan: a boss made of solid titanium that reflects its own strength.")
    @Header("Times are in seconds unless the name says otherwise. Changes apply on /boss reload.")
    public static class Titan extends OkaeriConfig implements BossSettings {

        @CustomKey("settings-version")
        @Comment("Used by the plugin to update old default values once. Don't change it.")
        public int settingsVersion = 1;

        @Comment("How the event runs.")
        public Schedule schedule = new Schedule();

        public Boss boss = new Boss();

        @Comment("Where the Titan can spawn. The scheduler goes through them in order.")
        @Comment("Add one in-game with /boss setspawn titan <name>.")
        public Map<String, SpawnPoint> spawns = defaultSpawns();

        @Comment("Top 3 by damage. Commands run from console.")
        @Comment("%player% = the player's name, %damage% = how much damage they did.")
        public Rewards rewards = new Rewards();

        @Comment("The boss picks a random ready ability, uses it, waits gap-seconds, then picks again.")
        @Comment("message: sent to players near the boss when it starts. \"\" = none. <boss> works.")
        public Abilities abilities = new Abilities();

        @CustomKey("shattered-core")
        @Comment("Ultimate: fires once when the boss drops to health-percent.")
        @Comment("The Titan breaks into core fragments around the arena. Players must destroy them all in time:")
        @Comment("all destroyed = the boss is stunned and takes extra damage; any left = it reforms and heals.")
        @Comment("Iron Rain falls and loot spawners appear during it, and the boss is enraged afterwards.")
        public ShatteredCore shatteredCore = new ShatteredCore();

        @Comment("Custom items. Each is tagged jfg:item_id = <id> so other JFG plugins can read it.")
        public Items items = new Items();

        @Comment("Extra block/item display effects (debris, shards, orbiting plates).")
        public Visuals visuals = new Visuals();

        @Comment("Boss bar and name tags. For the TAB scoreboard, use the PlaceholderAPI placeholders:")
        @Comment("%titan_active% (true/false), %titan_x%, %titan_y%, %titan_z%, %titan_world%, %titan_health%,")
        @Comment("%titan_max%, %titan_percent%, %titan_left%, %titan_damage%, %titan_rank%")
        public Hud hud = new Hud();

        @Comment("MiniMessage format. Set a message list to [] to turn it off.")
        @Comment("Placeholders: <boss>, <spawn>, <x>, <y>, <z>, <player>, <place>, <damage>")
        public Messages messages = new Messages();

        @Override public @NotNull Schedule schedule() { return schedule; }
        @Override public @NotNull Boss boss() { return boss; }
        @Override public @NotNull Rewards rewards() { return rewards; }
        @Override public @NotNull Visuals visuals() { return visuals; }
        @Override public @NotNull Hud hud() { return hud; }
        @Override public @NotNull Messages messages() { return messages; }
        @Override public @Nullable Map<String, SpawnPoint> spawns() { return spawns; }
        @Override public void setSpawns(@NotNull Map<String, SpawnPoint> spawns) { this.spawns = spawns; }
        @Override public int firstDelaySeconds() { return abilities.firstDelaySeconds; }
        @Override public int gapSeconds() { return abilities.gapSeconds; }
        @Override public double ultimateHealthPercent() { return shatteredCore.healthPercent; }
        @Override public double minionTargetRange() { return abilities.fighterSlaves.targetRange; }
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

        @CustomKey("rising-delay-seconds")
        @Comment("After the rising message, wait this long (silently) before the boss spawns, so players can get there.")
        public int risingDelaySeconds = 30;

        @CustomKey("hit-sounds")
        @Comment({"Played at the boss each time a player damages it, as sound:volume:pitch.",
                "Sound ids: https://minecraft.wiki/w/Sounds.json (for example block.anvil.land)"})
        public List<String> hitSounds = List.of("entity.iron_golem.hurt:1.2:0.6", "block.anvil.land:0.35:1.8",
                "block.chain.hit:1.0:0.7");

        @CustomKey("hit-pitch-rise")
        @Comment("how much higher the hit sounds get as the boss loses health (0 = off, 0.5 = up to 50% higher)")
        public double hitPitchRise = 0.4;

        @CustomKey("crit-sounds")
        @Comment("extra sounds on critical hits")
        public List<String> critSounds = List.of("entity.player.attack.crit:1.0:0.8", "block.anvil.use:0.5:1.4");

        @Comment("How big the boss is. 1.0 is the mob's normal size.")
        public double scale = 2.0;

        @CustomKey("attack-damage")
        public double attackDamage = 18;

        @CustomKey("movement-speed")
        @Comment("normal is 0.25")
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

        @CustomKey("burst-interval-ticks")
        @Comment("while hardened, the shell fires titanium shards outward this often. 0 = off")
        public int burstIntervalTicks = 30;
        @CustomKey("burst-radius")
        public double burstRadius = 6;
        @CustomKey("burst-damage")
        public double burstDamage = 6;
        @CustomKey("burst-knockback")
        public double burstKnockback = 0.9;
        @CustomKey("shard-count")
        public int shardCount = 12;
        @CustomKey("shard-material")
        @Comment("item shown for each flying shard")
        public String shardMaterial = "IRON_INGOT";
        @Comment("titanium plates orbit the boss while hardened")
        public boolean plates = true;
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
        @Comment("what the thrown anchor looks like")
        public String material = "ANVIL";
        @CustomKey("item-model")
        @Comment("resource pack model for the thrown anchor, like \"jfg:titan_anchor\". \"\" = plain material")
        public String itemModel = "";
    }

    public static class ShatteredCore extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("health-percent")
        public double healthPercent = 30;

        public String message = "<dark_red><bold>!</bold></dark_red> <boss> <red>SHATTERS! <gray>Destroy every <aqua>core fragment</aqua> before it reforms!";

        @CustomKey("break-ticks")
        @Comment("the boss cracks apart for this long before the fragments fly out. It can't be damaged.")
        public int breakTicks = 40;

        @CustomKey("fragment-count")
        public int fragmentCount = 4;
        @CustomKey("min-distance")
        public double minDistance = 8;
        @CustomKey("max-distance")
        public double maxDistance = 14;
        @CustomKey("fragment-health")
        public double fragmentHealth = 150;
        @CustomKey("fragment-size")
        @Comment("how big each fragment and its hitbox are")
        public double fragmentSize = 1.6;
        @CustomKey("fragment-block")
        @Comment("what the fragments look like")
        public String fragmentBlock = "IRON_BLOCK";
        @CustomKey("glow-color")
        public String glowColor = "#7FD4FF";
        @CustomKey("fragment-name-tag")
        @Comment("Placeholders: <health>, <max>, <percent>")
        public String fragmentNameTag = "<aqua>Core Fragment <dark_gray>| <red>❤ <white><health><gray>/<max>";

        @CustomKey("duration-seconds")
        @Comment("time to destroy the fragments")
        public int durationSeconds = 20;

        @CustomKey("heal-percent-per-fragment")
        @Comment("boss heals this percent of its max health for each fragment still alive at the end")
        public double healPercentPerFragment = 5;

        @CustomKey("stun-seconds")
        @Comment("if every fragment is destroyed, the boss stands stunned this long...")
        public int stunSeconds = 6;
        @CustomKey("stun-damage-percent")
        @Comment("...and takes this percent of normal damage while stunned")
        public double stunDamagePercent = 150;

        @CustomKey("action-bar")
        @Comment("shown to nearby players during the phase. Placeholders: <left>, <total>, <time>. \"\" = off")
        public String actionBar = "<aqua>Core fragments: <white><left></white>/<total> <dark_gray>| <gray>Reforms in <white><time>s";

        @CustomKey("fragment-destroyed")
        public String fragmentDestroyed = "<yellow><player> <gray>shattered a core fragment! <white><left></white> left.";
        @CustomKey("all-destroyed")
        public String allDestroyed = "<boss> <green>collapses, stunned! <gray>Hit it now!";
        public String reformed = "<boss> <red>reforms and heals <white><heal>%</white>!";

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

        @Comment("Fixed Titan loot spawner spots (x,y,z) for /boss setpoint. Empty = random spots around the boss.")
        public List<String> spawners = new ArrayList<>();

        @Comment("Fixed Shattered Core fragment spots (x,y,z) for /boss setpoint. Empty = random spots around the boss.")
        public List<String> fragments = new ArrayList<>();

        @Comment("Fixed Absolute Zero brazier spots (x,y,z) for /boss setpoint. Empty = random spots around the boss.")
        public List<String> braziers = new ArrayList<>();

        @Comment("Where /boss join teleports players (x,y,z,yaw,pitch). Empty = the spawn itself.")
        public String warp = "";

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

        /** The raw list behind one /boss setpoint kind. Unknown kinds give an empty list. */
        public @NotNull List<String> entries(@NotNull String kind) {
            List<String> list = switch (kind) {
                case "spawner" -> spawners;
                case "fragment" -> fragments;
                case "brazier" -> braziers;
                default -> List.of();
            };
            return list == null ? List.of() : list; // a blank line in the file loads as null
        }

        /** Takes over another spawn's points and warp, for when a spawn is moved. */
        public void copyExtrasFrom(@NotNull SpawnPoint other) {
            spawners = new ArrayList<>(other.entries("spawner"));
            fragments = new ArrayList<>(other.entries("fragment"));
            braziers = new ArrayList<>(other.entries("brazier"));
            warp = other.warp;
        }

        /** The points of one kind as block-centered locations, skipping bad entries. Empty if the world isn't loaded. */
        public @NotNull List<Location> points(@NotNull String kind) {
            World loaded = Bukkit.getWorld(world);
            if (loaded == null) return List.of();
            List<Location> out = new ArrayList<>();
            for (String entry : entries(kind)) {
                String[] parts = entry.split(",");
                if (parts.length < 3) continue;
                try {
                    out.add(new Location(loaded, Integer.parseInt(parts[0].trim()) + 0.5,
                            Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()) + 0.5));
                } catch (NumberFormatException ignored) {
                }
            }
            return out;
        }

        /** The /boss join destination: the warp if set, else the spawn. Null if the world isn't loaded. */
        public @Nullable Location warpLocation() {
            Location spawn = toLocation();
            if (spawn == null || warp == null || warp.isBlank()) return spawn;
            String[] parts = warp.split(",");
            try {
                Location at = new Location(spawn.getWorld(), Double.parseDouble(parts[0].trim()),
                        Double.parseDouble(parts[1].trim()), Double.parseDouble(parts[2].trim()));
                if (parts.length >= 5) {
                    at.setYaw(Float.parseFloat(parts[3].trim()));
                    at.setPitch(Float.parseFloat(parts[4].trim()));
                }
                return at;
            } catch (RuntimeException ex) {
                return spawn;
            }
        }
    }

    public static class Rewards extends OkaeriConfig {
        @Comment("Replace these with your crate plugin's key commands.")
        public List<String> first = List.of("crate key give %player% boss 2");
        public List<String> second = List.of("crate key give %player% boss 1", "crate key give %player% prime 1");
        public List<String> third = List.of("crate key give %player% boss 1");

        @CustomKey("item-chances")
        @Comment({"Custom item drop chances (0.0 to 1.0) for 1st, 2nd and 3rd place, by item id.",
                "Any item id from /boss giveitem works. Use 0 for never."})
        public Map<String, List<Double>> itemChances = defaultChances();

        private static Map<String, List<Double>> defaultChances() {
            Map<String, List<Double>> chances = new LinkedHashMap<>();
            chances.put("titans_heart", List.of(1.0, 0.25, 0.25));
            chances.put("titanium_plating", List.of(0.5, 0.35, 0.2));
            chances.put("titan_trophy", List.of(1.0, 0.0, 0.0));
            chances.put("titanium_banner_hat", List.of(0.25, 0.1, 0.05));
            chances.put("titan_summoning_core", List.of(0.05, 0.0, 0.0));
            chances.put("titan_stand", List.of(0.15, 0.1, 0.05));
            chances.put("titan_helmet", List.of(0.1, 0.05, 0.03));
            chances.put("titan_chestplate", List.of(0.05, 0.03, 0.01));
            chances.put("titan_leggings", List.of(0.08, 0.04, 0.02));
            chances.put("titan_boots", List.of(0.08, 0.04, 0.02));
            return chances;
        }

        public List<String> forPlace(int index) {
            return switch (index) {
                case 0 -> first;
                case 1 -> second;
                case 2 -> third;
                default -> List.of();
            };
        }

        public static double chance(List<Double> chances, int index) {
            if (chances == null || index < 0 || index >= chances.size()) return 0;
            Double chance = chances.get(index);
            return chance == null ? 0 : Math.clamp(chance, 0.0, 1.0);
        }
    }

    public static class Items extends OkaeriConfig {
        @CustomKey("titans-heart")
        @Comment("Upgrade material for power tools. Can't be crafted or placed.")
        public ItemSettings titansHeart = new ItemSettings("BEACON",
                "<gradient:#8e9aa6:#e8f4ff><bold>Titan's Heart</bold></gradient>",
                List.of("<gray>The still-humming titanium core of the Titan.",
                        "<gray>Used to upgrade <white>power tools<gray>.",
                        "",
                        "<dark_gray>Cannot be crafted or placed."));

        @CustomKey("titanium-plating")
        @Comment("Drop it onto a chestplate in your inventory. Only works against mobs, never in PvP.")
        public ItemSettings titaniumPlating = new ItemSettings("IRON_INGOT",
                "<gradient:#b8c6d1:#ffffff>Titanium Plating</gradient>",
                List.of("<gray>Drop onto a <white>chestplate</white> to reinforce it.",
                        "",
                        "<gray>Against mobs only:",
                        "<dark_gray>• <white>-<reduction>%</white> <gray>damage taken",
                        "<dark_gray>• <white><reflect>%</white> <gray>of it reflected back",
                        "",
                        "<dark_gray>No effect in PvP."));

        public Plating plating = new Plating();

        @CustomKey("titan-trophy")
        @Comment("Cosmetic head for the winners. Placeholders: <player>, <place>, <damage>, <date>")
        public ItemSettings titanTrophy = new ItemSettings("PLAYER_HEAD",
                "<gradient:#8e9aa6:#e8f4ff><bold>Titan Trophy</bold></gradient>",
                List.of("<gray>Slayer: <yellow><player>",
                        "<gray>Place: <white>#<place> <gray>with <white><damage></white> damage",
                        "<gray>Date: <white><date>"));

        @CustomKey("trophy-date-format")
        public String trophyDateFormat = "yyyy-MM-dd";

        @CustomKey("titanium-scrap")
        @Comment("Dropped by Fighter Slaves. Used in the Titan crafting recipes.")
        public ItemSettings titaniumScrap = new ItemSettings("IRON_NUGGET",
                "<gradient:#8e9aa6:#d7e3ee>Titanium Scrap</gradient>",
                List.of("<gray>Torn from a Fighter Slave.",
                        "<gray>Used to craft <white>Titan</white> items."));

        @CustomKey("scrap-drop")
        public ScrapDrop scrapDrop = new ScrapDrop();

        @CustomKey("titan-summoning-core")
        @Comment("Right-click near a Titan spawn point to summon the Titan there.")
        public ItemSettings titanSummoningCore = new ItemSettings("HEAVY_CORE",
                "<gradient:#ff6b6b:#e8f4ff><bold>Titan Summoning Core</bold></gradient>",
                List.of("<gray>Right-click within <white><distance></white> blocks",
                        "<gray>of a Titan arena to awaken the Titan.",
                        "",
                        "<dark_gray>Single use."));

        public Summoning summoning = new Summoning();

        @CustomKey("titanium-banner-hat")
        @Comment("Cosmetic banner you wear on your head.")
        public ItemSettings titaniumBannerHat = new ItemSettings("LIGHT_GRAY_BANNER",
                "<gradient:#b8c6d1:#ffffff>Titanium Banner Hat</gradient>",
                List.of("<gray>Wear it on your head to show",
                        "<gray>you fought the <white>Titan</white>.",
                        "",
                        "<dark_gray>Cosmetic."));

        @CustomKey("banner-patterns")
        @Comment({"Patterns on the banner hat, bottom to top, as pattern:color.",
                "Patterns: https://minecraft.wiki/w/Banner/Patterns (use the ids, e.g. stripe_top, gradient)"})
        public List<String> bannerPatterns = List.of("gradient:gray", "stripe_middle:white",
                "border:black", "circle:light_blue", "flower:white");

        @CustomKey("titan-stand")
        @Comment("Place it and dress it in Titan armor to generate shards. Placeholder: <rate>")
        public ItemSettings titanStand = new ItemSettings("ARMOR_STAND",
                "<gradient:#8e9aa6:#e8f4ff><bold>Titan Reactor</bold></gradient>",
                List.of("<gray>Generates <aqua><rate> shards</aqua><gray>/min on its own.",
                        "<gray>Dress it in <white>Titan armor</white> for more.",
                        "",
                        "<dark_gray>Sneak + right-click to collect."));

        @CustomKey("titan-helmet")
        public ItemSettings titanHelmet = armor("IRON_HELMET", "Titan Helmet");
        @CustomKey("titan-chestplate")
        public ItemSettings titanChestplate = armor("IRON_CHESTPLATE", "Titan Chestplate");
        @CustomKey("titan-leggings")
        public ItemSettings titanLeggings = armor("IRON_LEGGINGS", "Titan Leggings");
        @CustomKey("titan-boots")
        public ItemSettings titanBoots = armor("IRON_BOOTS", "Titan Boots");

        public Generator generator = new Generator();
        public Recipes recipes = new Recipes();

        private static ItemSettings armor(String material, String name) {
            return new ItemSettings(material, "<gradient:#8e9aa6:#e8f4ff>" + name + "</gradient>",
                    List.of("<gray>Put it on a <white>Titan Reactor</white>:",
                            "<dark_gray>• <aqua>+<rate> shards</aqua><gray>/min"));
        }
    }

    public static class ScrapDrop extends OkaeriConfig {
        @Comment("chance (0.0 to 1.0) of a drop when a player kills one of the boss's minions")
        public double chance = 1.0;
        public int min = 1;
        public int max = 2;

        /** How many to drop this time. Often 0 if the chance is low. */
        public int roll() {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            if (chance <= 0 || random.nextDouble() >= chance) return 0;
            int least = Math.max(0, Math.min(min, max));
            return random.nextInt(least, Math.max(least, max) + 1);
        }
    }

    public static class Summoning extends OkaeriConfig {
        @CustomKey("max-distance")
        @Comment("how close to a saved Titan spawn the player must be")
        public double maxDistance = 48;
        public String summoned = "<gradient:#ff6b6b:#e8f4ff><bold>TITAN</bold></gradient> <dark_gray>» <yellow><player> <gray>used a Summoning Core at <white><spawn></white>!";
        @CustomKey("too-far")
        public String tooFar = "<red>You must be within <white><distance></white> blocks of a Titan arena.";
        @CustomKey("already-running")
        public String alreadyRunning = "<red>The Titan is already awake.";
        @CustomKey("unavailable")
        public String unavailable = "<red>The Titan can't be summoned right now.";
    }

    public static class Generator extends OkaeriConfig {
        @Comment("shards per minute for the stand and for each Titan armor piece on it")
        @CustomKey("stand-rate")
        public int standRate = 2;
        @CustomKey("helmet-rate")
        public int helmetRate = 3;
        @CustomKey("chestplate-rate")
        public int chestplateRate = 10;
        @CustomKey("leggings-rate")
        public int leggingsRate = 5;
        @CustomKey("boots-rate")
        public int bootsRate = 5;

        @CustomKey("interval-seconds")
        @Comment("how often shards are generated (rates are scaled to stay per minute)")
        public int intervalSeconds = 60;

        @CustomKey("pay-command")
        @Comment("console command that gives shards. Placeholders: %player%, %amount%")
        public String payCommand = "shards give %player% %amount%";

        @CustomKey("auto-deposit")
        @Comment({"true: pay the owner straight away while they're online (stored while offline).",
                "false: shards pile up in the stand until the owner collects them."})
        public boolean autoDeposit = false;

        @CustomKey("max-stored")
        @Comment("the reactor stops filling up at this many shards")
        public int maxStored = 1500;

        @CustomKey("custom-look")
        @Comment({"true: it looks like a reactor. A 3D model for players with the resource pack, a simpler one made of blocks for everyone else.",
                "false: a normal armor stand."})
        public boolean customLook = true;

        @CustomKey("name-tag")
        @Comment("Placeholders: <owner>, <rate>, <stored>, <max>")
        public String nameTag = "<gradient:#8e9aa6:#e8f4ff>Titan Reactor</gradient> <dark_gray>| <aqua><rate>/min <dark_gray>| <white><stored></white><gray>/<max>";

        public String collected = "<gray>Collected <aqua><amount> shards</aqua> from your Titan Reactor.";
        @CustomKey("nothing-stored")
        public String nothingStored = "<gray>Your Titan Reactor has nothing to collect yet.";
        @CustomKey("not-owner")
        public String notOwner = "<red>This Titan Reactor belongs to <white><owner></white>.";
        public String placed = "<gray>Titan Reactor placed. Dress it in <white>Titan armor</white> and <white>sneak + right-click</white> to collect shards.";
    }

    public static class Recipes extends OkaeriConfig {
        @Comment("Crafting recipes. S = Titanium Scrap, H = Titan's Heart. Changes apply on /boss reload.")
        public boolean enabled = true;
        @CustomKey("titanium-plating")
        public boolean titaniumPlating = true;
        @CustomKey("titan-stand")
        public boolean titanStand = true;
        @CustomKey("titan-armor")
        public boolean titanArmor = true;
        @CustomKey("titan-summoning-core")
        public boolean titanSummoningCore = true;
        @CustomKey("titanium-banner-hat")
        public boolean titaniumBannerHat = true;
    }

    public static class Plating extends OkaeriConfig {
        @CustomKey("damage-reduction-percent")
        @Comment("less damage taken from mobs (and mob arrows) while wearing a plated chestplate")
        public double damageReductionPercent = 15;

        @CustomKey("reflect-percent")
        @Comment("percent of the mob's hit sent back to it")
        public double reflectPercent = 10;

        @CustomKey("lore-line")
        @Comment("added to the chestplate's lore when plated")
        public String loreLine = "<gradient:#b8c6d1:#ffffff>✦ Titanium Plated</gradient> <dark_gray>(PvE)";

        @CustomKey("applied-message")
        public String appliedMessage = "<gray>Your chestplate is now <white>Titanium Plated</white>.";
        @CustomKey("already-message")
        public String alreadyMessage = "<red>That chestplate is already plated.";
    }

    public static class ItemSettings extends OkaeriConfig {
        @Comment("If this isn't a valid item, a default is used.")
        public String material = "BEACON";

        @CustomKey("display-name")
        public String displayName = "Item";

        public List<String> lore = List.of();

        public boolean glow = true;

        @CustomKey("item-model")
        @Comment("Resource pack item model, like \"jfg:titans_heart\". Leave empty to keep the normal look.")
        public String itemModel = "";

        public ItemSettings() {
        }

        public ItemSettings(String material, String displayName, List<String> lore) {
            this.material = material;
            this.displayName = displayName;
            this.lore = lore;
        }
    }

    public static class Messages extends OkaeriConfig {
        public List<String> start = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>has risen at <white><spawn></white> <gray>(<white><x>, <y>, <z></white>)!",
                "<gray>Deal the most damage to earn <yellow>Boss Keys</yellow> and a <white>Titan's Heart</white>.",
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

        @CustomKey("item-received")
        @Comment("<item> = the item's name")
        public String itemReceived = "<gray>You received <item><gray>!";

        @CustomKey("cannot-place")
        public String cannotPlace = "<red>Titan items can't be placed.";

        @Comment({"Broadcast when a boss starts rising, rising-delay-seconds before it spawns.",
                "The click runs /boss join so players can teleport to the arena."})
        public List<String> rising = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>is rising in <white><world></white> at <white><spawn></white>!",
                "<gray>It awakens in <white><delay></white> seconds. <click:run_command:'/boss join titan'><hover:show_text:'<gray>Teleport to the arena'><green><bold>[CLICK TO JOIN]</bold></green></hover></click>",
                ""
        );

        @CustomKey("death-messages")
        @Comment({"Replaces the death message when a player dies to the boss. Empty = keep vanilla's.",
                "Each key is an attack: melee, a minion, or an ability's name.",
                "Placeholders: <player>, <boss>"})
        public Map<String, String> deathMessages = defaultDeathMessages();

        private static Map<String, String> defaultDeathMessages() {
            Map<String, String> messages = new LinkedHashMap<>();
            messages.put("melee", "<red>☠</red> <white><player></white> <gray>was crushed by <boss><gray>.");
            messages.put("slave", "<red>☠</red> <white><player></white> <gray>was torn apart by a <white>Fighter Slave</white><gray>.");
            messages.put("earthquake", "<red>☠</red> <white><player></white> <gray>was swallowed by <boss><gray>'s <white>Earthquake</white>.");
            messages.put("anchor-throw", "<red>☠</red> <white><player></white> <gray>was flattened by <boss><gray>'s <white>Anchor</white>.");
            messages.put("magnetic-pull", "<red>☠</red> <white><player></white> <gray>was slammed by <boss><gray>'s <white>Magnetic Pull</white>.");
            messages.put("titanium-shell", "<red>☠</red> <white><player></white> <gray>was shredded by <white>titanium shards</white><gray>.");
            messages.put("shattered-core", "<red>☠</red> <white><player></white> <gray>was buried under <boss><gray>'s <white>Iron Rain</white>.");
            return messages;
        }

        @CustomKey("join-teleported")
        public String joinTeleported = "<gray>Teleported to <boss><gray>'s arena.";
        @CustomKey("join-not-running")
        public String joinNotRunning = "<red>That boss isn't rising or fighting right now.";

    }

    public static class Visuals extends OkaeriConfig {
        @Comment("false = particles and sounds only")
        public boolean enabled = true;

        @CustomKey("debris-percent")
        @Comment("how many debris pieces fly out of impacts, in percent. Lower it if the effects lag.")
        public int debrisPercent = 100;

        @CustomKey("death-shatter")
        @Comment("the boss bursts into chunks when it dies")
        public boolean deathShatter = true;
    }

    public static class Hud extends OkaeriConfig {
        @Comment("Each player sees their own bar.")
        @Comment("Placeholders: <boss>, <health>, <max>, <percent>, <left>, <x>, <y>, <z>, <damage>, <rank>")
        public String bar = "<boss> <gray>| <red>❤ <health></red><gray>/<max> <gray>| <white><x>, <y>, <z> <gray>| <yellow>⚔ <damage>";

        @CustomKey("boss-name-tag")
        @Comment("Name above the boss. Same placeholders as the bar, minus <damage> and <rank>.")
        public String bossNameTag = "<boss> <dark_gray>| <red>❤ <white><health><gray>/<max>";

        @CustomKey("slave-name-tag")
        @Comment("Name above each of the boss's minions. Placeholders: <health>, <max>, <percent>")
        public String slaveNameTag = "<gray>Fighter Slave <dark_gray>| <red>❤ <white><health><gray>/<max>";

        @CustomKey("no-damage-text")
        @Comment("what <damage> and <rank> show before a player has hit the boss")
        public String noDamageText = "0";

        public Scoreboard scoreboard = new Scoreboard();
    }

    public static class Scoreboard extends OkaeriConfig {
        @Comment({"Shown through the TAB plugin while the boss is alive, only to players in the boss's world.",
                "It overrides TAB's normal scoreboard and gives it back when the fight ends or the player leaves the world.",
                "Uses TAB formatting (&-codes, &#RRGGBB) and PlaceholderAPI: %titan_health%, %titan_max%, %titan_percent%,",
                "%titan_left%, %titan_x%, %titan_y%, %titan_z%, %titan_world%, %titan_damage%, %titan_rank%, %titan_spawn%"})
        public boolean enabled = true;
        public String title = "&#8e9aa6&lTITAN BOSS";
        public List<String> lines = List.of(
                "&7&m                    ",
                "&fHealth: &c%titan_health%&7/%titan_max%",
                "&fTime left: &e%titan_left%",
                "",
                "&fLocation:",
                " &7%titan_x%, %titan_y%, %titan_z%",
                "",
                "&fYour damage: &e%titan_damage%",
                "&fYour rank: &6%titan_rank%",
                "&7&m                    "
        );
    }

    // ---- Frost Warden ----

    @Header("The Frost Warden: slow and freezing. Its hits stack Frostbite until you turn to ice.")
    @Header("Times are in seconds unless the name says otherwise. Changes apply on /boss reload.")
    public static class FrostWarden extends OkaeriConfig implements BossSettings {

        @CustomKey("settings-version")
        @Comment("Used by the plugin to update old default values once. Don't change it.")
        public int settingsVersion = 1;

        @Comment({"How the event runs. Only one boss can be up at a time: a scheduled run is skipped while another boss is up.",
                "Keep every-hours different from the Titan's, or the same boss may be skipped every time."})
        public Schedule schedule = wardenSchedule();

        public Boss boss = wardenBoss();

        @Comment("Where the Frost Warden can spawn. The scheduler goes through them in order.")
        @Comment("Add one in-game with /boss setspawn frost_warden <name>.")
        public Map<String, SpawnPoint> spawns = new LinkedHashMap<>();

        @Comment("Top 3 by damage. Commands run from console.")
        @Comment("%player% = the player's name, %damage% = how much damage they did.")
        public Rewards rewards = wardenRewards();

        public WardenBody body = new WardenBody();

        @Comment("Cold that builds up on players. Enough stacks and they freeze solid.")
        public FrostbiteSettings frostbite = new FrostbiteSettings();

        @Comment("The boss picks a random ready ability, uses it, waits gap-seconds, then picks again.")
        @Comment("message: sent to players near the boss when it starts. \"\" = none. <boss> works.")
        @Comment("stacks: how much Frostbite it adds.")
        public WardenAbilities abilities = new WardenAbilities();

        @CustomKey("absolute-zero")
        @Comment("Ultimate: fires once when the boss drops to health-percent.")
        @Comment("The boss seals itself in ice while the cold takes over. Only the braziers keep players warm.")
        @Comment("Any brazier still lit at the end = the ice shatters and the boss is stunned. All out = everyone freezes and it heals.")
        @Comment("Either way it is enraged afterwards.")
        public AbsoluteZero absoluteZero = new AbsoluteZero();

        @Comment("Custom items. Each is tagged jfg:item_id = <id> so other JFG plugins can read it.")
        public WardenItems items = new WardenItems();

        @Comment("Extra block/item display effects (crown, ice blocks, debris).")
        public Visuals visuals = new Visuals();

        @Comment("Boss bar, name tags and scoreboard. PlaceholderAPI: %bosses_active%, %bosses_health% and so on")
        @Comment("show whichever boss is up right now (same names as the %titan_...% ones).")
        public Hud hud = wardenHud();

        @Comment("MiniMessage format. Set a message list to [] to turn it off.")
        @Comment("Placeholders: <boss>, <spawn>, <x>, <y>, <z>, <player>, <place>, <damage>")
        public Messages messages = wardenMessages();

        @Override public @NotNull Schedule schedule() { return schedule; }
        @Override public @NotNull Boss boss() { return boss; }
        @Override public @NotNull Rewards rewards() { return rewards; }
        @Override public @NotNull Visuals visuals() { return visuals; }
        @Override public @NotNull Hud hud() { return hud; }
        @Override public @NotNull Messages messages() { return messages; }
        @Override public @Nullable Map<String, SpawnPoint> spawns() { return spawns; }
        @Override public void setSpawns(@NotNull Map<String, SpawnPoint> spawns) { this.spawns = spawns; }
        @Override public int firstDelaySeconds() { return abilities.firstDelaySeconds; }
        @Override public int gapSeconds() { return abilities.gapSeconds; }
        @Override public double ultimateHealthPercent() { return absoluteZero.healthPercent; }
        @Override public double minionTargetRange() { return abilities.frozenGuard.targetRange; }

        /**
         * Moves a config saved with the first, slower Frost Warden to the faster numbers. Runs once, and only
         * changes values that still have the old default, so anything edited by hand stays.
         *
         * @return true if the config has to be saved
         */
        public boolean speedUpOldDefaults() {
            if (settingsVersion >= 2) return false;
            settingsVersion = 2;
            Boss b = wardenBoss();
            WardenAbilities now = new WardenAbilities(), a = abilities;
            if (boss.attackDamage == 14) boss.attackDamage = b.attackDamage;
            if (boss.movementSpeed == 0.21) boss.movementSpeed = b.movementSpeed;
            if (a.firstDelaySeconds == 5) a.firstDelaySeconds = now.firstDelaySeconds;
            if (a.gapSeconds == 4) a.gapSeconds = now.gapSeconds;
            if (a.glacierSpikes.cooldownSeconds == 14) a.glacierSpikes.cooldownSeconds = now.glacierSpikes.cooldownSeconds;
            if (a.glacierSpikes.warningTicks == 24) a.glacierSpikes.warningTicks = now.glacierSpikes.warningTicks;
            if (a.glacierSpikes.damage == 10) a.glacierSpikes.damage = now.glacierSpikes.damage;
            if (a.frozenGuard.cooldownSeconds == 45) a.frozenGuard.cooldownSeconds = now.frozenGuard.cooldownSeconds;
            if (a.frozenGuard.attackDamage == 5) a.frozenGuard.attackDamage = now.frozenGuard.attackDamage;
            if (a.frostBreath.cooldownSeconds == 18) a.frostBreath.cooldownSeconds = now.frostBreath.cooldownSeconds;
            if (a.frostBreath.windupTicks == 20) a.frostBreath.windupTicks = now.frostBreath.windupTicks;
            if (a.frostBreath.damagePerSecond == 4) a.frostBreath.damagePerSecond = now.frostBreath.damagePerSecond;
            a.whiteout.enabled = now.whiteout.enabled;
            a.icePrison.enabled = now.icePrison.enabled;
            return true;
        }

        /**
         * Adds death messages and item chances that are newer than the server's file, since the config
         * library keeps a saved list as it is. To turn one off, set it to "" or 0 instead of deleting it.
         *
         * @return true if something was added
         */
        public boolean addMissingEntries() {
            Map<String, String> deaths = withDefaults(wardenDeathMessages(), messages.deathMessages);
            Map<String, List<Double>> chances = withDefaults(wardenChances(), rewards.itemChances);
            boolean changed = !deaths.equals(messages.deathMessages) || !chances.equals(rewards.itemChances);
            messages.deathMessages = deaths;
            rewards.itemChances = chances;
            return changed;
        }
    }

    public static class WardenBody extends OkaeriConfig {
        @Comment("What it holds. Only for looks: its damage is boss.attack-damage. \"\" = nothing.")
        public String weapon = "DIAMOND_SWORD";

        @CustomKey("crown-block")
        @Comment("the ice shards floating around its head")
        public String crownBlock = "PACKED_ICE";
        @CustomKey("crown-shards")
        @Comment("0 = no crown")
        public int crownShards = 6;

        @CustomKey("attack-interval-ticks")
        @Comment("Time between its normal hits (20 ticks = 1 second). A normal mob takes 20.")
        @Comment("Players can't be hurt again within 10 ticks, so lower than 11 does nothing. 0 = normal mob speed.")
        public int attackIntervalTicks = 12;

        @Comment("snowflakes drifting around it")
        public boolean snow = true;
    }

    public static class WardenAbilities extends OkaeriConfig {
        @CustomKey("first-delay-seconds")
        @Comment("wait after spawning before the first ability")
        public int firstDelaySeconds = 3;

        @CustomKey("gap-seconds")
        @Comment("wait between one ability ending and the next one starting")
        public int gapSeconds = 2;

        @CustomKey("glacier-spikes")
        public GlacierSpikes glacierSpikes = new GlacierSpikes();
        @CustomKey("ice-rush")
        public IceRush iceRush = new IceRush();
        public Whiteout whiteout = new Whiteout();
        @CustomKey("frozen-guard")
        public FrozenGuard frozenGuard = new FrozenGuard();
        @CustomKey("ice-prison")
        public IcePrison icePrison = new IcePrison();
        @CustomKey("frost-breath")
        public FrostBreath frostBreath = new FrostBreath();
    }

    public static class GlacierSpikes extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 8;
        public String message = "<boss> <gray>calls up <aqua>Glacier Spikes</aqua>. <red>Get out of the circle!";

        @Comment("marks every player this close to the boss")
        public double range = 20;
        @Comment("size of each circle")
        public double radius = 2;
        @CustomKey("warning-ticks")
        @Comment("time to get out before the ice erupts (20 ticks = 1 second)")
        public int warningTicks = 18;
        public double damage = 14;
        public int stacks = 2;
        @Comment("upward push when hit")
        public double knockup = 0.6;
    }

    public static class IceRush extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 10;
        public String message = "<boss> <gray>charges with an <aqua>Ice Rush</aqua>!";

        @Comment("rushes at a random player this close")
        public double range = 20;
        @CustomKey("windup-ticks")
        @Comment("short pause before it dashes")
        public int windupTicks = 8;
        @CustomKey("dash-speed")
        @Comment("blocks per tick")
        public double dashSpeed = 1.2;
        @Comment("slashes after the dash. Each hits everyone in front of it.")
        public int slashes = 3;
        @Comment("damage of each slash")
        public double damage = 9;
        public double reach = 4.5;
        @Comment("Frostbite added by the last slash")
        public int stacks = 1;
    }

    public static class Whiteout extends OkaeriConfig {
        public boolean enabled = false;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 30;
        public String message = "<boss> <gray>vanishes into a <white>Whiteout</white>. <red>Watch for footprints!";

        @CustomKey("duration-seconds")
        public int durationSeconds = 4;
        @Comment("players this close to the boss are blinded")
        public double range = 24;
        @CustomKey("walk-speed")
        @Comment("how fast it sneaks up on its target (1 = its normal speed)")
        public double walkSpeed = 1.4;
        @CustomKey("strike-delay-ticks")
        @Comment("time between it reappearing behind someone and the strike landing")
        public int strikeDelayTicks = 10;
        @CustomKey("strike-reach")
        public double strikeReach = 4.5;
        public double damage = 12;
        public int stacks = 1;
    }

    public static class FrozenGuard extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 35;
        public String message = "<boss> <gray>raises its <aqua>Frozen Guard</aqua>!";

        public int count = 6;
        @CustomKey("max-alive")
        @Comment("never more than this many alive at once")
        public int maxAlive = 6;
        @CustomKey("spawn-radius")
        public double spawnRadius = 4;
        public double health = 60;
        @CustomKey("attack-damage")
        public double attackDamage = 7;
        public int stacks = 1;
        @CustomKey("movement-speed")
        @Comment("normal is 0.25")
        public double movementSpeed = 0.25;
        @CustomKey("target-range")
        public double targetRange = 20;
        @Comment("What they hold. Only for looks. They always fight up close.")
        public String weapon = "IRON_SWORD";
    }

    public static class IcePrison extends OkaeriConfig {
        public boolean enabled = false;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 35;
        @Comment("<player> = who got trapped")
        public String message = "<boss> <gray>locks <yellow><player></yellow> in an <aqua>Ice Prison</aqua>. <red>Break the ice!";
        @Comment("sent when teammates break it before it melts")
        public String broken = "<yellow><player></yellow> <gray>was freed from the ice!";

        @Comment("The player with the most damage is trapped, if they're this close to the boss.")
        public double range = 24;
        @Comment("health of the ice")
        public double health = 80;
        @CustomKey("duration-seconds")
        @Comment("melts by itself after this")
        public int durationSeconds = 6;
        @CustomKey("damage-per-second")
        @Comment("dealt to the trapped player. The boss and its guards can't hit them meanwhile.")
        public double damagePerSecond = 2;
        @CustomKey("prisoner-can-break")
        @Comment("true = the trapped player can break out alone")
        public boolean prisonerCanBreak = false;
        @CustomKey("name-tag")
        @Comment("Placeholders: <health>, <max>, <percent>")
        public String nameTag = "<aqua>❄ Ice Prison <dark_gray>| <red>❤ <white><health><gray>/<max>";
    }

    public static class FrostBreath extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 12;
        public String message = "<boss> <gray>breathes in... <red>Get out of the way!";

        @CustomKey("windup-ticks")
        @Comment("the boss stands still this long first. It doesn't turn once it has picked a direction.")
        public int windupTicks = 12;
        @CustomKey("duration-seconds")
        public int durationSeconds = 3;
        @Comment("how far it reaches")
        public double range = 10;
        @Comment("how wide the cone is, in degrees")
        public double angle = 60;
        @CustomKey("damage-per-second")
        public double damagePerSecond = 7;
        @CustomKey("stacks-per-second")
        public int stacksPerSecond = 1;
    }

    public static class AbsoluteZero extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("health-percent")
        public double healthPercent = 25;

        public String message = "<dark_aqua><bold>!</bold></dark_aqua> <boss> <aqua>unleashes ABSOLUTE ZERO! <gray>Keep the <gold>braziers</gold> burning!";

        @CustomKey("duration-seconds")
        @Comment("how long the braziers have to last. The boss can't be damaged during it.")
        public int durationSeconds = 30;

        @Comment("players this close to the boss feel the cold")
        public double range = 40;
        @CustomKey("cold-seconds-per-stack")
        @Comment("outside every lit brazier's ring, one Frostbite stack is added this often")
        public double coldSecondsPerStack = 2;

        @CustomKey("brazier-count")
        public int brazierCount = 3;
        @CustomKey("min-distance")
        public double minDistance = 8;
        @CustomKey("max-distance")
        public double maxDistance = 13;
        @CustomKey("brazier-radius")
        @Comment("size of the warm ring around each brazier")
        public double brazierRadius = 5;

        @CustomKey("burn-seconds")
        @Comment("how long each brazier burns without fuel. Once out, it stays out.")
        public int burnSeconds = 12;
        @CustomKey("fuel-seconds")
        @Comment("added by right-clicking a brazier with one Ember or one fuel item")
        public int fuelSeconds = 8;
        @CustomKey("max-burn-seconds")
        @Comment("a brazier can't be filled past this, so players have to keep coming back")
        public int maxBurnSeconds = 20;
        @Comment("Items that work besides Embers.")
        public List<String> fuel = List.of("COAL", "CHARCOAL");

        @CustomKey("brazier-tag")
        @Comment("Text above a burning brazier. Placeholder: <time>")
        public String brazierTag = "<gold>♨ <white><time>s</white><newline><gray>Right-click with an <gold>Ember</gold> or <white>coal</white>";
        @CustomKey("brazier-out-tag")
        public String brazierOutTag = "<dark_gray>Burnt out";

        @CustomKey("guard-wave-seconds")
        @Comment("Frozen Guards keep coming this often, up to their max-alive. 0 = none")
        public int guardWaveSeconds = 10;

        @CustomKey("stun-seconds")
        @Comment("if a brazier survives, the boss stands stunned this long...")
        public int stunSeconds = 6;
        @CustomKey("stun-damage-percent")
        @Comment("...and takes this percent of normal damage while stunned")
        public double stunDamagePercent = 150;
        @CustomKey("heal-percent")
        @Comment("if every brazier goes out, the boss heals this percent of its max health")
        public double healPercent = 10;

        @CustomKey("action-bar")
        @Comment("shown to nearby players, after their Frostbite if they have any. Placeholders: <time>, <lit>, <total>. \"\" = off")
        public String actionBar = "<aqua>Absolute Zero <white><time>s</white> <dark_gray>| <gold>♨ <white><lit></white><gray>/<total>";
        @CustomKey("brazier-out")
        @Comment("Placeholder: <lit> = how many still burn")
        public String brazierOut = "<red>A brazier has gone out! <gray><white><lit></white> still burning.";
        public String survived = "<boss><gray>'s ice <green>shatters! <gray>It's stunned, hit it now!";
        public String failed = "<red>The last fire dies. <boss> <gray>heals <white><heal>%</white> and the cold takes everyone!";

        public Enrage enrage = new Enrage();
    }

    public static class WardenItems extends OkaeriConfig {
        @CustomKey("frost-ember")
        @Comment("Dropped by Frozen Guards. Fuel for the braziers.")
        public ItemSettings frostEmber = new ItemSettings("BLAZE_POWDER",
                "<gradient:#ff9a3c:#ffe08a>Ember</gradient>",
                List.of("<gray>Still warm, pulled from a Frozen Guard.",
                        "<gray>Right-click a <gold>brazier</gold> during",
                        "<aqua>Absolute Zero</aqua><gray> to keep it burning."));

        @CustomKey("ember-drop")
        public ScrapDrop emberDrop = new ScrapDrop();

        @CustomKey("frost-shard")
        @Comment("Dropped by Frozen Guards. Used in the Frost Warden crafting recipes.")
        public ItemSettings frostShard = new ItemSettings("PRISMARINE_SHARD",
                "<gradient:#5fb8ff:#e6fbff>Frost Shard</gradient>",
                List.of("<gray>Chipped off a Frozen Guard.",
                        "<gray>Used to craft <aqua>Frost Warden</aqua> items."));

        @CustomKey("shard-drop")
        public ScrapDrop shardDrop = new ScrapDrop();

        @CustomKey("frozen-core")
        @Comment("Upgrade material for power tools, and an ingredient. Can't be crafted.")
        public ItemSettings frozenCore = new ItemSettings("HEART_OF_THE_SEA",
                "<gradient:#5fb8ff:#e6fbff><bold>Frozen Core</bold></gradient>",
                List.of("<gray>The Frost Warden's heart. It never thaws.",
                        "<gray>Used to upgrade <white>power tools<gray>",
                        "<gray>and to craft a <aqua>Coolant Cell</aqua>.",
                        "",
                        "<dark_gray>Cannot be crafted."));

        @CustomKey("frost-lantern")
        @Comment("Works while held in the offhand. It only looks like a lantern (item-model), so it can't be placed by accident.")
        public ItemSettings frostLantern = looksLike("minecraft:soul_lantern", "PRISMARINE_CRYSTALS",
                "<gradient:#5fb8ff:#e6fbff>Frost Lantern</gradient>",
                List.of("<gray>Hold it in your <white>offhand</white>:",
                        "<dark_gray>• <gray>Powder snow doesn't freeze you",
                        "<dark_gray>• <gray>Only <white><percent>%</white> of the Warden's <aqua>Frostbite</aqua>"));

        public Lantern lantern = new Lantern();

        @CustomKey("coolant-cell")
        @Comment("Right-click a Titan Reactor with it. One per stand. It drops again when the stand is broken.")
        public ItemSettings coolantCell = looksLike("minecraft:blue_ice", "PRISMARINE_CRYSTALS",
                "<gradient:#5fb8ff:#e6fbff><bold>Coolant Cell</bold></gradient>",
                List.of("<gray>Right-click your <white>Titan Reactor</white> to cool it:",
                        "<dark_gray>• <aqua>+<bonus>%</aqua> <gray>shards per minute",
                        "",
                        "<dark_gray>One per stand."));

        public Coolant coolant = new Coolant();

        @CustomKey("warden-trophy")
        @Comment("Cosmetic head for the winners. Placeholders: <player>, <place>, <damage>, <date>")
        public ItemSettings wardenTrophy = new ItemSettings("PLAYER_HEAD",
                "<gradient:#5fb8ff:#e6fbff><bold>Frost Warden Trophy</bold></gradient>",
                List.of("<gray>Slayer: <yellow><player>",
                        "<gray>Place: <white>#<place> <gray>with <white><damage></white> damage",
                        "<gray>Date: <white><date>"));

        @CustomKey("trophy-date-format")
        public String trophyDateFormat = "yyyy-MM-dd";

        public WardenRecipes recipes = new WardenRecipes();
    }

    public static class Lantern extends OkaeriConfig {
        @CustomKey("frostbite-percent")
        @Comment("how much Frostbite its holder gets, in percent of normal")
        public double frostbitePercent = 50;

        @CustomKey("powder-snow-immunity")
        public boolean powderSnowImmunity = true;
    }

    public static class Coolant extends OkaeriConfig {
        @CustomKey("bonus-percent")
        @Comment("extra shards per minute on the stand it's in, rounded to whole shards (25 becomes 30)")
        public double bonusPercent = 20;

        @CustomKey("name-tag-suffix")
        @Comment("added to the name of a cooled stand")
        public String nameTagSuffix = " <aqua>❄";
        public String installed = "<gray>Your Titan Reactor is now cooled: <aqua>+<bonus>% shards</aqua>.";
        @CustomKey("already-installed")
        public String alreadyInstalled = "<red>That Titan Reactor already has a Coolant Cell.";
    }

    public static class WardenRecipes extends OkaeriConfig {
        @Comment("Crafting recipes, made from Frost Shards. The Coolant Cell also needs a Frozen Core. Changes apply on /boss reload.")
        public boolean enabled = true;
        @CustomKey("frost-lantern")
        public boolean frostLantern = true;
        @CustomKey("coolant-cell")
        public boolean coolantCell = true;
    }

    public static class FrostbiteSettings extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("melee-stacks")
        @Comment("stacks added by each of the boss's normal hits. Fully blocking with a shield adds none.")
        public int meleeStacks = 1;

        @CustomKey("melee-stack-seconds")
        @Comment("Its normal hits add stacks at most this often per player, so attacking faster doesn't freeze faster. 0 = every hit.")
        public double meleeStackSeconds = 1;

        @CustomKey("slowness-at")
        @Comment("Slowness I from this many stacks")
        public int slownessAt = 3;

        @CustomKey("freeze-at")
        @Comment("frozen solid at this many stacks")
        public int freezeAt = 5;

        @CustomKey("freeze-seconds")
        public double freezeSeconds = 2;

        @CustomKey("immunity-seconds")
        @Comment("no new stacks for this long after thawing")
        public double immunitySeconds = 4;

        @CustomKey("heat-blocks")
        @Comment("Standing near one of these removes stacks. Campfires only count while lit.")
        public List<String> heatBlocks = List.of("CAMPFIRE", "SOUL_CAMPFIRE", "LAVA");

        @CustomKey("heat-radius")
        @Comment("how close, in blocks (up to 6)")
        public int heatRadius = 3;

        @CustomKey("heat-seconds-per-stack")
        public double heatSecondsPerStack = 2;

        @CustomKey("action-bar")
        @Comment("Placeholders: <stacks>, <max>")
        public String actionBar = "<aqua>❄ Frostbite <white><stacks></white><gray>/<max>";

        @CustomKey("warming-text")
        @Comment("shown instead while near heat")
        public String warmingText = "<aqua>❄ Frostbite <white><stacks></white><gray>/<max> <gold>♨ Warming up";

        @CustomKey("frozen-text")
        public String frozenText = "<aqua><bold>❄ FROZEN ❄</bold>";
    }

    private static Schedule wardenSchedule() {
        Schedule schedule = new Schedule();
        schedule.everyHours = 8;
        return schedule;
    }

    private static Boss wardenBoss() {
        Boss boss = new Boss();
        boss.name = "<gradient:#5fb8ff:#e6fbff><bold>Frost Warden</bold></gradient>";
        boss.health = 6000;
        boss.hitSounds = List.of("entity.stray.hurt:1.2:0.6", "block.glass.hit:1.0:0.8", "block.glass.break:0.3:1.5");
        boss.critSounds = List.of("entity.player.attack.crit:1.0:0.8", "block.amethyst_cluster.break:0.9:1.2");
        boss.scale = 2.5;
        boss.attackDamage = 18;
        boss.movementSpeed = 0.27;
        return boss;
    }

    private static Rewards wardenRewards() {
        Rewards rewards = new Rewards();
        rewards.itemChances = wardenChances();
        return rewards;
    }

    private static Map<String, List<Double>> wardenChances() {
        Map<String, List<Double>> chances = new LinkedHashMap<>();
        chances.put("frozen_core", List.of(1.0, 0.25, 0.25));
        chances.put("warden_trophy", List.of(1.0, 0.0, 0.0));
        chances.put("frost_lantern", List.of(0.25, 0.1, 0.05));
        return chances;
    }

    /** Default entries the saved map doesn't have yet, plus everything it does have. */
    private static <V> Map<String, V> withDefaults(Map<String, V> defaults, @Nullable Map<String, V> saved) {
        if (saved != null) defaults.putAll(saved);
        return defaults;
    }

    private static Hud wardenHud() {
        Hud hud = new Hud();
        hud.slaveNameTag = "<aqua>Frozen Guard <dark_gray>| <red>❤ <white><health><gray>/<max>";
        hud.scoreboard.title = "&#5fb8ff&lFROST WARDEN";
        hud.scoreboard.lines = hud.scoreboard.lines.stream().map(line -> line.replace("%titan_", "%bosses_")).toList();
        return hud;
    }

    private static Messages wardenMessages() {
        Messages messages = new Messages();
        messages.start = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>has risen at <white><spawn></white> <gray>(<white><x>, <y>, <z></white>)!",
                "<gray>Stay near <gold>fire</gold> to shake off <aqua>Frostbite</aqua>. Top damage earns <yellow>Boss Keys</yellow> and a <aqua>Frozen Core</aqua>.",
                "");
        messages.killed = List.of("", "<boss> <gray>has been shattered!");
        messages.escaped = List.of("<boss> <gray>faded into the blizzard. No rewards were given.");
        messages.rising = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>is rising in <white><world></white> at <white><spawn></white>!",
                "<gray>It awakens in <white><delay></white> seconds. <click:run_command:'/boss join frost_warden'><hover:show_text:'<gray>Teleport to the arena'><green><bold>[CLICK TO JOIN]</bold></green></hover></click>",
                "");
        messages.deathMessages = wardenDeathMessages();
        return messages;
    }

    private static Map<String, String> wardenDeathMessages() {
        Map<String, String> messages = new LinkedHashMap<>();
        messages.put("melee", "<red>☠</red> <white><player></white> <gray>was cut down by <boss><gray>.");
        messages.put("frozen-guard", "<red>☠</red> <white><player></white> <gray>fell to the <aqua>Frozen Guard</aqua><gray>.");
        messages.put("glacier-spikes", "<red>☠</red> <white><player></white> <gray>was impaled by <boss><gray>'s <aqua>Glacier Spikes</aqua>.");
        messages.put("ice-rush", "<red>☠</red> <white><player></white> <gray>was cut to pieces by <boss><gray>'s <aqua>Ice Rush</aqua>.");
        messages.put("whiteout", "<red>☠</red> <white><player></white> <gray>never saw <boss> <gray>coming.");
        messages.put("ice-prison", "<red>☠</red> <white><player></white> <gray>froze to death in <boss><gray>'s <aqua>Ice Prison</aqua>.");
        messages.put("frost-breath", "<red>☠</red> <white><player></white> <gray>was frozen by <boss><gray>'s <aqua>Frost Breath</aqua>.");
        return messages;
    }

    // ---- Blood Reaver ----

    @Header("The Blood Reaver: every hit he lands makes him faster. Dodge him to slow him down.")
    @Header("Times are in seconds unless the name says otherwise. Changes apply on /boss reload.")
    public static class BloodReaver extends OkaeriConfig implements BossSettings {

        @Comment({"How the event runs. Only one boss can be up at a time: a scheduled run is skipped while another boss is up.",
                "Keep every-hours different from the other bosses', or the same boss may be skipped every time."})
        public Schedule schedule = reaverSchedule();

        @Comment("attack-damage and movement-speed are without Frenzy.")
        public Boss boss = reaverBoss();

        @Comment("Where the Blood Reaver can spawn. The scheduler goes through them in order.")
        @Comment("Add one in-game with /boss setspawn blood_reaver <name>.")
        public Map<String, SpawnPoint> spawns = new LinkedHashMap<>();

        @Comment("Top 3 by damage. Commands run from console.")
        @Comment("%player% = the player's name, %damage% = how much damage they did.")
        public Rewards rewards = reaverRewards();

        public ReaverBody body = new ReaverBody();

        @Comment("Each hit he lands adds a stack. Everything between 0 stacks and max-stacks scales evenly.")
        public FrenzySettings frenzy = new FrenzySettings();

        @Comment("The boss picks a random ready ability, uses it, waits gap-seconds, then picks again.")
        @Comment("message: sent to players near the boss when it starts. \"\" = none. <boss> works.")
        @Comment("Damage is without Frenzy. Every attack that lands adds a stack; hitting several players at once counts as one.")
        public ReaverAbilities abilities = new ReaverAbilities();

        @CustomKey("blood-moon")
        @Comment("Ultimate: fires once when the boss drops to health-percent.")
        @Comment("He is locked at full Frenzy and attacks nonstop. Players must deal enough damage before the time is up:")
        @Comment("enough = he collapses and takes extra damage; not enough = he heals.")
        @Comment("Either way he is enraged afterwards, and missing only costs him half his Frenzy from then on.")
        public BloodMoon bloodMoon = new BloodMoon();

        @Comment("Custom items. Each is tagged jfg:item_id = <id> so other JFG plugins can read it.")
        public ReaverItems items = new ReaverItems();

        @Comment("Extra block/item display effects (debris).")
        public Visuals visuals = new Visuals();

        @Comment("Boss bar, name tags and scoreboard. <frenzy> works in the bar and the name tag.")
        @Comment("PlaceholderAPI: %bosses_health%, %bosses_frenzy% and so on, while he is up.")
        public Hud hud = reaverHud();

        @Comment("MiniMessage format. Set a message list to [] to turn it off.")
        @Comment("Placeholders: <boss>, <spawn>, <x>, <y>, <z>, <player>, <place>, <damage>")
        public Messages messages = reaverMessages();

        @Override public @NotNull Schedule schedule() { return schedule; }
        @Override public @NotNull Boss boss() { return boss; }
        @Override public @NotNull Rewards rewards() { return rewards; }
        @Override public @NotNull Visuals visuals() { return visuals; }
        @Override public @NotNull Hud hud() { return hud; }
        @Override public @NotNull Messages messages() { return messages; }
        @Override public @Nullable Map<String, SpawnPoint> spawns() { return spawns; }
        @Override public void setSpawns(@NotNull Map<String, SpawnPoint> spawns) { this.spawns = spawns; }
        @Override public int firstDelaySeconds() { return abilities.firstDelaySeconds; }
        @Override public int gapSeconds() { return abilities.gapSeconds; }
        @Override public double ultimateHealthPercent() { return bloodMoon.healthPercent; }
        @Override public double minionTargetRange() { return abilities.bloodThralls.targetRange; }

        /** Same as the Frost Warden's: adds map entries that are newer than the server's file. */
        public boolean addMissingEntries() {
            Map<String, String> deaths = withDefaults(reaverDeathMessages(), messages.deathMessages);
            Map<String, List<Double>> chances = withDefaults(reaverChances(), rewards.itemChances);
            boolean changed = !deaths.equals(messages.deathMessages) || !chances.equals(rewards.itemChances);
            messages.deathMessages = deaths;
            rewards.itemChances = chances;
            return changed;
        }
    }

    public static class ReaverBody extends OkaeriConfig {
        @Comment("What he holds in both hands. Only for looks: his damage is boss.attack-damage. \"\" = nothing.")
        public String weapon = "NETHERITE_AXE";

        @CustomKey("axe-particles")
        @Comment("red particles around the axes that get thicker and brighter with Frenzy")
        public boolean axeParticles = true;
    }

    public static class FrenzySettings extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("max-stacks")
        public int maxStacks = 10;

        @CustomKey("reset-seconds")
        @Comment("He loses every stack after this long without landing a hit. Dodged and fully blocked hits don't count.")
        public double resetSeconds = 4;

        @CustomKey("attack-interval-ticks")
        @Comment("time between his normal hits with no stacks (20 ticks = 1 second)")
        public int attackIntervalTicks = 20;

        @CustomKey("attack-interval-ticks-full")
        @Comment("the same at max stacks. Players can't be hurt again within 10 ticks, so lower than 11 does nothing.")
        public int attackIntervalTicksFull = 11;

        @CustomKey("damage-percent-full")
        @Comment("extra damage at max stacks")
        public double damagePercentFull = 30;

        @CustomKey("speed-percent-full")
        @Comment("extra movement speed at max stacks")
        public double speedPercentFull = 40;

        @CustomKey("full-message")
        @Comment("sent to players near him when he reaches max stacks. \"\" = none. <boss> works.")
        public String fullMessage = "<boss> <gray>is in a <red><bold>full Frenzy</bold></red>! Dodge his hits to calm him.";
    }

    public static class ReaverAbilities extends OkaeriConfig {
        @CustomKey("first-delay-seconds")
        @Comment("wait after spawning before the first ability")
        public int firstDelaySeconds = 3;

        @CustomKey("gap-seconds")
        @Comment("wait between one ability ending and the next one starting")
        public int gapSeconds = 2;

        @CustomKey("leaping-slam")
        public LeapingSlam leapingSlam = new LeapingSlam();
        public Whirlwind whirlwind = new Whirlwind();
        @CustomKey("axe-throw")
        public AxeThrow axeThrow = new AxeThrow();
        @CustomKey("butchers-combo")
        public ButchersCombo butchersCombo = new ButchersCombo();
        @CustomKey("blood-thralls")
        public BloodThralls bloodThralls = new BloodThralls();
    }

    public static class LeapingSlam extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 9;
        @Comment("<player> = who he jumps at")
        public String message = "<boss> <gray>leaps at <yellow><player></yellow>!";

        @Comment("jumps at the farthest player within this many blocks")
        public double range = 24;
        @CustomKey("windup-ticks")
        @Comment("the circle follows the player this long (20 ticks = 1 second), then stays put")
        public int windupTicks = 10;
        @CustomKey("flight-ticks")
        @Comment("time in the air, which is the time to get out of the circle")
        public int flightTicks = 16;
        @CustomKey("arc-height")
        public double arcHeight = 5;
        public double radius = 3.5;
        public double damage = 16;
        @Comment("upward push when hit")
        public double knockup = 0.5;
    }

    public static class Whirlwind extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 14;
        public String message = "<boss> <gray>spins into a <red>Whirlwind</red>. <red>Back off!";

        @Comment("only used when a player is this close")
        public double range = 10;
        @CustomKey("duration-seconds")
        public double durationSeconds = 3;
        @Comment("blocks per tick. A walking player does 0.22, a sprinting one 0.28.")
        public double speed = 0.25;
        public double radius = 3.5;
        @Comment("per hit, about twice a second")
        public double damage = 7;
    }

    public static class AxeThrow extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 11;
        public String message = "<boss> <gray>hurls his <red>axes</red>! They come back.";

        @Comment("how far the axes fly. They turn around early at a wall.")
        public double range = 16;
        @Comment("blocks per tick")
        public double speed = 1.0;
        @Comment("size of the flying axes")
        public double scale = 2.2;
        @CustomKey("hit-radius")
        public double hitRadius = 1.5;
        @Comment("each axe can hit a player once on the way out and once on the way back")
        public double damage = 12;
    }

    public static class ButchersCombo extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 12;
        public String message = "<boss> <gray>starts a <red>Butcher's Combo</red>. <red>Sidestep the last swing!";

        @Comment("rushes at a random player this close")
        public double range = 12;
        @CustomKey("dash-speed")
        @Comment("blocks per tick")
        public double dashSpeed = 1.0;
        @Comment("quick swings before the heavy one. Each hits everyone in front of him.")
        public int swings = 4;
        @Comment("damage of each quick swing")
        public double damage = 8;
        public double reach = 4.5;

        @CustomKey("heavy-damage")
        public double heavyDamage = 18;
        @CustomKey("heavy-windup-ticks")
        @Comment("he stops turning and marks the ground this long before the heavy swing lands")
        public int heavyWindupTicks = 14;
        @CustomKey("heavy-length")
        public double heavyLength = 7;
        @CustomKey("heavy-width")
        public double heavyWidth = 3;
    }

    public static class BloodThralls extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 35;
        public String message = "<boss> <gray>calls his <red>Blood Thralls</red>!";

        public int count = 4;
        @CustomKey("max-alive")
        @Comment("never more than this many alive at once")
        public int maxAlive = 4;
        @CustomKey("spawn-radius")
        public double spawnRadius = 4;
        public double health = 40;
        @CustomKey("attack-damage")
        public double attackDamage = 6;
        @CustomKey("movement-speed")
        @Comment("normal is 0.23. The game makes them a little faster while they hunt.")
        public double movementSpeed = 0.27;
        @CustomKey("target-range")
        public double targetRange = 24;
        @Comment("What they hold. Only for looks.")
        public String weapon = "GOLDEN_AXE";
    }

    public static class BloodMoon extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("health-percent")
        public double healthPercent = 30;

        public String message = "<dark_red><bold>!</bold></dark_red> <boss> <red>calls the BLOOD MOON! <gray>Bring him down before it sets!";

        @CustomKey("duration-seconds")
        public int durationSeconds = 25;

        @CustomKey("damage-per-player")
        @Comment("The damage goal is this much for each player within range when it starts...")
        public double damagePerPlayer = 200;
        @CustomKey("max-damage")
        @Comment("...but never more than this")
        public double maxDamage = 1500;
        public double range = 40;

        @CustomKey("attack-gap-seconds")
        @Comment("Pause between his attacks during it. Their cooldowns don't count.")
        public double attackGapSeconds = 1;

        @CustomKey("moon-block")
        @Comment("The moon above the arena. Only a display, no real block. \"\" = none")
        public String moonBlock = "REDSTONE_BLOCK";
        @CustomKey("moon-height")
        public double moonHeight = 18;
        @CustomKey("moon-size")
        public double moonSize = 6;

        @Comment("Second boss bar with the damage goal. Placeholders: <dealt>, <goal>, <time>")
        public String bar = "<red>☽ Blood Moon <gray>| <white><dealt></white>/<goal> damage <gray>| <white><time>s";

        @CustomKey("stun-seconds")
        @Comment("if players reach the goal, he collapses for this long...")
        public int stunSeconds = 6;
        @CustomKey("stun-damage-percent")
        @Comment("...and takes this percent of normal damage meanwhile")
        public double stunDamagePercent = 150;
        @CustomKey("heal-percent")
        @Comment("if they don't, he heals this percent of his max health")
        public double healPercent = 10;

        public String reached = "<boss> <green>collapses! <gray>Hit him now!";
        public String failed = "<red>The Blood Moon sets. <boss> <gray>heals <white><heal>%</white>!";

        public Enrage enrage = new Enrage();
    }

    public static class ReaverItems extends OkaeriConfig {
        @Comment("Upgrade material for power tools, and an ingredient. Can't be crafted.")
        public ItemSettings bloodstone = looksLike("minecraft:redstone_block", "HEART_OF_THE_SEA",
                "<gradient:#8b0000:#ff3b3b><bold>Bloodstone</bold></gradient>",
                List.of("<gray>Cut from the Blood Reaver. It still beats.",
                        "<gray>Used to upgrade <white>power tools<gray>",
                        "<gray>and to craft a <red>Reaver's Whetstone</red>.",
                        "",
                        "<dark_gray>Cannot be crafted."));

        @CustomKey("blood-shard")
        @Comment("Dropped by Blood Thralls. Used to craft the Reaver's Whetstone.")
        public ItemSettings bloodShard = looksLike("minecraft:redstone", "PRISMARINE_SHARD",
                "<gradient:#8b0000:#ff3b3b>Blood Shard</gradient>",
                List.of("<gray>Left behind by a Blood Thrall.",
                        "<gray>Used to craft a <red>Reaver's Whetstone</red>."));

        @CustomKey("shard-drop")
        public ScrapDrop shardDrop = new ScrapDrop();

        @CustomKey("reavers-whetstone")
        @Comment("Pick it up in your inventory and click a sword or axe with it. Works once per weapon.")
        public ItemSettings reaversWhetstone = looksLike("minecraft:flint", "PRISMARINE_CRYSTALS",
                "<gradient:#8b0000:#ff3b3b><bold>Reaver's Whetstone</bold></gradient>",
                List.of("<gray>Click a <white>sword</white> or <white>axe</white> with it to sharpen it:",
                        "<dark_gray>• <red>+<bonus>%</red> <gray>damage to boss minions",
                        "",
                        "<dark_gray>No effect on players or bosses."));

        public Whetstone whetstone = new Whetstone();

        @CustomKey("reaver-trophy")
        @Comment("Cosmetic head for the winners. Placeholders: <player>, <place>, <damage>, <date>")
        public ItemSettings reaverTrophy = new ItemSettings("PLAYER_HEAD",
                "<gradient:#8b0000:#ff3b3b><bold>Blood Reaver Trophy</bold></gradient>",
                List.of("<gray>Slayer: <yellow><player>",
                        "<gray>Place: <white>#<place> <gray>with <white><damage></white> damage",
                        "<gray>Date: <white><date>"));

        @CustomKey("trophy-date-format")
        public String trophyDateFormat = "yyyy-MM-dd";

        public ReaverRecipes recipes = new ReaverRecipes();
    }

    public static class Whetstone extends OkaeriConfig {
        @CustomKey("bonus-percent")
        @Comment("extra damage to the minions of every boss. Changes also apply to weapons that are already sharpened.")
        public double bonusPercent = 25;

        @CustomKey("lore-line")
        @Comment("added to the weapon's lore. Placeholder: <bonus>")
        public String loreLine = "<gradient:#8b0000:#ff3b3b>✦ Reaver Sharpened</gradient> <dark_gray>(boss minions)";

        @CustomKey("applied-message")
        public String appliedMessage = "<gray>Your weapon is now <red>Reaver Sharpened</red>.";
        @CustomKey("already-message")
        public String alreadyMessage = "<red>That weapon is already sharpened.";
    }

    public static class ReaverRecipes extends OkaeriConfig {
        @Comment("Crafting recipe: a Bloodstone surrounded by Blood Shards. Changes apply on /boss reload.")
        public boolean enabled = true;
        @CustomKey("reavers-whetstone")
        public boolean reaversWhetstone = true;
    }

    private static Map<String, List<Double>> reaverChances() {
        Map<String, List<Double>> chances = new LinkedHashMap<>();
        chances.put("bloodstone", List.of(1.0, 0.25, 0.25));
        chances.put("reaver_trophy", List.of(1.0, 0.0, 0.0));
        return chances;
    }

    /** An item that only looks like another one, so it can't be placed or used as it. */
    private static ItemSettings looksLike(String model, String material, String name, List<String> lore) {
        ItemSettings settings = new ItemSettings(material, name, lore);
        settings.itemModel = model;
        return settings;
    }

    private static Schedule reaverSchedule() {
        Schedule schedule = new Schedule();
        schedule.everyHours = 10;
        return schedule;
    }

    private static Boss reaverBoss() {
        Boss boss = new Boss();
        boss.name = "<gradient:#8b0000:#ff3b3b><bold>Blood Reaver</bold></gradient>";
        boss.health = 6500;
        boss.hitSounds = List.of("entity.zombified_piglin.hurt:1.2:0.6", "entity.player.attack.strong:0.8:0.7");
        boss.critSounds = List.of("entity.player.attack.crit:1.0:0.8", "entity.piglin_brute.hurt:0.8:0.7");
        boss.scale = 2.3;
        boss.attackDamage = 16;
        boss.movementSpeed = 0.25;
        return boss;
    }

    private static Rewards reaverRewards() {
        Rewards rewards = new Rewards();
        rewards.itemChances = reaverChances();
        return rewards;
    }

    private static Hud reaverHud() {
        Hud hud = new Hud();
        hud.bar = "<boss> <gray>| <red>❤ <health></red><gray>/<max> <gray>| <#ff3b3b>Frenzy <white><frenzy></white> <gray>| <white><x>, <y>, <z> <gray>| <yellow>⚔ <damage>";
        hud.slaveNameTag = "<red>Blood Thrall <dark_gray>| <red>❤ <white><health><gray>/<max>";
        hud.scoreboard.title = "&#ff3b3b&lBLOOD REAVER";
        List<String> lines = new ArrayList<>(hud.scoreboard.lines.stream().map(line -> line.replace("%titan_", "%bosses_")).toList());
        lines.add(2, "&fFrenzy: &c%bosses_frenzy%");
        hud.scoreboard.lines = List.copyOf(lines);
        return hud;
    }

    private static Messages reaverMessages() {
        Messages messages = new Messages();
        messages.start = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>has risen at <white><spawn></white> <gray>(<white><x>, <y>, <z></white>)!",
                "<gray>Every hit he lands feeds his <red>Frenzy</red>, so <white>dodge</white>. Top damage earns <yellow>Boss Keys</yellow> and a <red>Bloodstone</red>.",
                "");
        messages.killed = List.of("", "<boss> <gray>has bled out!");
        messages.escaped = List.of("<boss> <gray>lost interest and walked away. No rewards were given.");
        messages.rising = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>is rising in <white><world></white> at <white><spawn></white>!",
                "<gray>He awakens in <white><delay></white> seconds. <click:run_command:'/boss join blood_reaver'><hover:show_text:'<gray>Teleport to the arena'><green><bold>[CLICK TO JOIN]</bold></green></hover></click>",
                "");
        messages.deathMessages = reaverDeathMessages();
        return messages;
    }

    private static Map<String, String> reaverDeathMessages() {
        Map<String, String> messages = new LinkedHashMap<>();
        messages.put("melee", "<red>☠</red> <white><player></white> <gray>was butchered by <boss><gray>.");
        messages.put("blood-thrall", "<red>☠</red> <white><player></white> <gray>was torn apart by a <red>Blood Thrall</red><gray>.");
        messages.put("leaping-slam", "<red>☠</red> <white><player></white> <gray>was crushed by <boss><gray>'s <red>Leaping Slam</red>.");
        messages.put("whirlwind", "<red>☠</red> <white><player></white> <gray>was shredded by <boss><gray>'s <red>Whirlwind</red>.");
        messages.put("axe-throw", "<red>☠</red> <white><player></white> <gray>caught one of <boss><gray>'s <red>axes</red>.");
        messages.put("butchers-combo", "<red>☠</red> <white><player></white> <gray>was carved up by <boss><gray>'s <red>Butcher's Combo</red>.");
        return messages;
    }

    // ---- Beastmaster ----

    @Header("The Beastmaster: a rider and his giant ravager. Two bosses, two health bars. Whoever dies last gets stronger.")
    @Header("Times are in seconds unless the name says otherwise. Changes apply on /boss reload.")
    public static class Beastmaster extends OkaeriConfig implements BossSettings {

        @Comment({"How the event runs. Only one boss can be up at a time: a scheduled run is skipped while another boss is up.",
                "Keep every-hours different from the other bosses', or the same boss may be skipped every time."})
        public Schedule schedule = beastmasterSchedule();

        @Comment({"The rider, and the settings for the whole fight. attack-damage is his melee once he's on foot,",
                "movement-speed is his walking speed before the first-kill bonus."})
        public Boss boss = beastmasterBoss();

        @Comment("The ravager he rides, with its own health. The fight is won when both are dead.")
        public Mount beast = new Mount();

        @Comment("Where the Beastmaster can spawn. The scheduler goes through them in order.")
        @Comment("Add one in-game with /boss setspawn beastmaster <name>.")
        public Map<String, SpawnPoint> spawns = new LinkedHashMap<>();

        @Comment("Top 3 by damage to the rider and the beast together. Commands run from console.")
        @Comment("%player% = the player's name, %damage% = how much damage they did.")
        public Rewards rewards = beastmasterRewards();

        public BeastmasterBody body = new BeastmasterBody();

        @CustomKey("first-kill")
        @Comment("What the survivor gains when the other one dies.")
        public FirstKill firstKill = new FirstKill();

        @Comment("The boss picks a random ready ability, uses it, waits gap-seconds, then picks again.")
        @Comment("message: sent to players near the boss when it starts. \"\" = none. <boss> works.")
        @Comment("Together: trample, roar, bolt-volley, wolf-pack. Rider alone: wolf-pack, spear-rush. Beast alone: roar, rampage.")
        public BeastmasterAbilities abilities = new BeastmasterAbilities();

        @Comment("Ultimate: fires once when the rider and the beast together drop to health-percent.")
        @Comment("Lines of ghost ravagers cross the arena while both keep fighting. Each line has one safe gap, marked green,")
        @Comment("and one golden ravager next to it. Enough golden hits stun whoever is alive; not enough heals them.")
        @Comment("Either way they are enraged afterwards.")
        public Stampede stampede = new Stampede();

        @Comment("Custom items. Each is tagged jfg:item_id = <id> so other JFG plugins can read it.")
        public BeastmasterItems items = new BeastmasterItems();

        @Comment("Extra block/item display effects (debris).")
        public Visuals visuals = new Visuals();

        @Comment("Boss bars, name tags and scoreboard. The rider and the beast each get their own bar and name tag:")
        @Comment("in those, <boss>, <health>, <max> and <percent> are the rider's or the beast's own.")
        @Comment("Everywhere: <rider_health>, <rider_max>, <beast_health>, <beast_max>.")
        @Comment("PlaceholderAPI, while he is up: %bosses_rider_health%, %bosses_beast_health% and so on. %bosses_health% is both together.")
        @Comment("The game hides the beast's name tag while it's ridden.")
        public Hud hud = beastmasterHud();

        @Comment("MiniMessage format. Set a message list to [] to turn it off.")
        @Comment("Placeholders: <boss>, <spawn>, <x>, <y>, <z>, <player>, <place>, <damage>")
        public Messages messages = beastmasterMessages();

        @Override public @NotNull Schedule schedule() { return schedule; }
        @Override public @NotNull Boss boss() { return boss; }
        @Override public @NotNull Mount mount() { return beast; }
        @Override public @NotNull Rewards rewards() { return rewards; }
        @Override public @NotNull Visuals visuals() { return visuals; }
        @Override public @NotNull Hud hud() { return hud; }
        @Override public @NotNull Messages messages() { return messages; }
        @Override public @Nullable Map<String, SpawnPoint> spawns() { return spawns; }
        @Override public void setSpawns(@NotNull Map<String, SpawnPoint> spawns) { this.spawns = spawns; }
        @Override public int firstDelaySeconds() { return abilities.firstDelaySeconds; }
        @Override public int gapSeconds() { return abilities.gapSeconds; }
        @Override public double ultimateHealthPercent() { return stampede.healthPercent; }
        @Override public double minionTargetRange() { return abilities.wolfPack.targetRange; }

        /** Same as the Frost Warden's: adds map entries that are newer than the server's file. */
        public boolean addMissingEntries() {
            Map<String, String> deaths = withDefaults(beastmasterDeathMessages(), messages.deathMessages);
            Map<String, List<Double>> chances = withDefaults(beastmasterChances(), rewards.itemChances);
            boolean changed = !deaths.equals(messages.deathMessages) || !chances.equals(rewards.itemChances);
            messages.deathMessages = deaths;
            rewards.itemChances = chances;
            return changed;
        }
    }

    /** A second boss that the first one rides. */
    public static class Mount extends OkaeriConfig {
        @Comment("Shown above it and on its boss bar.")
        public String name = "<gradient:#6b4a2b:#d9a066><bold>War Beast</bold></gradient>";

        public double health = 4000;

        @CustomKey("hit-sounds")
        @Comment("same format as boss.hit-sounds")
        public List<String> hitSounds = List.of("entity.ravager.hurt:1.2:0.7", "entity.player.attack.strong:0.8:0.6");

        @Comment("1.0 is a normal ravager.")
        public double scale = 1.5;

        @CustomKey("attack-damage")
        public double attackDamage = 16;

        @CustomKey("attack-interval-ticks")
        @Comment("time between its normal hits (20 ticks = 1 second)")
        public int attackIntervalTicks = 20;

        @CustomKey("attack-knockback")
        @Comment("how hard its normal hits push players back. A normal ravager has 1.5.")
        public double attackKnockback = 0.6;

        @CustomKey("movement-speed")
        @Comment("a normal ravager has 0.3")
        public double movementSpeed = 0.32;
    }

    public static class BeastmasterBody extends OkaeriConfig {
        @CustomKey("mounted-weapon")
        @Comment("What he holds while riding, and once he's on foot. Only for looks: his damage is boss.attack-damage. \"\" = nothing.")
        public String mountedWeapon = "CROSSBOW";

        @CustomKey("foot-weapon")
        public String footWeapon = "IRON_SPEAR";

        @CustomKey("attack-interval-ticks")
        @Comment("time between his normal hits on foot (20 ticks = 1 second)")
        public int attackIntervalTicks = 20;
    }

    public static class FirstKill extends OkaeriConfig {
        @CustomKey("rider-speed-percent")
        @Comment("the beast died first: extra movement speed for the rider on foot")
        public double riderSpeedPercent = 30;

        @CustomKey("beast-damage-percent")
        @Comment("the rider died first: extra damage for the Rabid beast")
        public double beastDamagePercent = 30;

        @CustomKey("beast-died-message")
        @Comment("sent to players near the fight. \"\" = none. <boss> = the rider, <beast> = the beast's name.")
        public String beastDiedMessage = "<beast> <gray>is dead! <boss> <gray>draws his <white>spear</white> and comes for you.";

        @CustomKey("rider-died-message")
        public String riderDiedMessage = "<boss> <gray>is dead! <beast> <gray>goes <red><bold>Rabid</bold></red>.";
    }

    public static class BeastmasterAbilities extends OkaeriConfig {
        @CustomKey("first-delay-seconds")
        @Comment("wait after spawning before the first ability")
        public int firstDelaySeconds = 3;

        @CustomKey("gap-seconds")
        @Comment("wait between one ability ending and the next one starting")
        public int gapSeconds = 2;

        public Trample trample = new Trample();
        public Roar roar = new Roar();
        @CustomKey("bolt-volley")
        public BoltVolley boltVolley = new BoltVolley();
        @CustomKey("wolf-pack")
        public WolfPack wolfPack = new WolfPack();
        @CustomKey("spear-rush")
        public SpearRush spearRush = new SpearRush();
        public Rampage rampage = new Rampage();
    }

    public static class Trample extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 10;
        public String message = "<boss><gray>'s beast is about to <red>Trample</red>. <red>Leave the lane!";

        @Comment("charges at a random player this close")
        public double range = 16;
        @CustomKey("windup-ticks")
        @Comment("how long the lane is marked before it charges (20 ticks = 1 second)")
        public int windupTicks = 20;
        @Comment("blocks per tick")
        public double speed = 1.3;
        @Comment("the lane ends early at a wall, a deep drop or the leash-radius")
        public double length = 20;
        public double width = 4;
        public double damage = 18;
        @Comment("sideways push when hit")
        public double knockback = 0.9;
    }

    public static class Roar extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 14;
        public String message = "";

        public double radius = 7;
        @CustomKey("windup-ticks")
        public int windupTicks = 14;
        @Comment("the Rabid bonus is added on top")
        public double damage = 6;
        public double knockback = 1.6;
        @Comment("upward push")
        public double knockup = 0.5;
    }

    public static class BoltVolley extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 8;
        public String message = "";

        @Comment("aims at a random player this close")
        public double range = 24;
        @CustomKey("windup-ticks")
        public int windupTicks = 12;
        public int bolts = 5;
        @CustomKey("spread-degrees")
        @Comment("angle between the first and the last bolt")
        public double spreadDegrees = 40;
        @Comment("blocks per tick")
        public double speed = 1.6;
        @Comment("per bolt. Several bolts hitting one player at the same moment count as one.")
        public double damage = 7;
        @CustomKey("hit-radius")
        @Comment("extra blocks around a player that still count as a hit")
        public double hitRadius = 0.3;
        @Comment("size of the bolts")
        public double scale = 1.2;
    }

    public static class WolfPack extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 35;
        public String message = "<boss> <gray>whistles for his <white>Wolf Pack</white>!";

        public int count = 5;
        @CustomKey("max-alive")
        @Comment("never more than this many alive at once")
        public int maxAlive = 5;
        @CustomKey("spawn-radius")
        public double spawnRadius = 5;
        public double scale = 1.3;
        public double health = 35;
        @CustomKey("attack-damage")
        public double attackDamage = 5;
        @CustomKey("movement-speed")
        @Comment("a normal wolf has 0.3")
        public double movementSpeed = 0.33;
        @CustomKey("target-range")
        public double targetRange = 24;
    }

    public static class SpearRush extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 8;
        public String message = "<boss> <gray>starts a <white>Spear Rush</white>!";

        @Comment("lunges at a random player this close")
        public double range = 18;
        @CustomKey("windup-ticks")
        @Comment("short pause before each lunge")
        public int windupTicks = 6;
        @CustomKey("lunge-speed")
        @Comment("blocks per tick")
        public double lungeSpeed = 1.2;
        @Comment("lunges in a row. Each ends in a stab that hits everyone on its line.")
        public int stabs = 3;
        @Comment("damage of each stab")
        public double damage = 9;
        public double reach = 5;
        public double width = 2.5;
    }

    public static class Rampage extends OkaeriConfig {
        public boolean enabled = true;
        @CustomKey("cooldown-seconds")
        public int cooldownSeconds = 12;
        public String message = "<red>The beast goes on a <bold>Rampage</bold>. Keep moving!";

        @Comment("goes for players this close, a new one each charge")
        public double range = 20;
        public int charges = 3;
        @CustomKey("windup-ticks")
        @Comment("how long each lane is marked before it charges")
        public int windupTicks = 14;
        public double speed = 1.5;
        public double length = 24;
        public double width = 4;
        @Comment("per charge. The Rabid bonus is not added, because only a Rabid beast does this.")
        public double damage = 14;
        public double knockback = 0.9;
    }

    public static class Stampede extends OkaeriConfig {
        public boolean enabled = true;

        @CustomKey("health-percent")
        @Comment("of the health of both together")
        public double healthPercent = 40;

        @Comment("<needed> = golden-hits")
        public String message = "<dark_red><bold>!</bold></dark_red> <red>A ghost STAMPEDE! <gray>Stand on the <green>green line</green> and hit <gold><needed> golden ravagers</gold>!";

        @CustomKey("duration-seconds")
        public int durationSeconds = 20;
        @CustomKey("line-seconds")
        @Comment("a new line this often")
        public double lineSeconds = 2.5;
        @CustomKey("windup-ticks")
        @Comment("how long a line is marked before it runs (20 ticks = 1 second)")
        public int windupTicks = 24;

        @Comment("strips side by side in each line, with one left empty as the safe gap (3 to 15)")
        public int lanes = 7;
        @CustomKey("lane-width")
        public double laneWidth = 3;
        @Comment("how far they run, with the fight in the middle. Strips end early at walls and deep drops.")
        public double length = 36;
        @Comment("size of the ghosts. 1.0 is a normal ravager.")
        public double scale = 1.2;
        @Comment("blocks per tick")
        public double speed = 0.9;
        public double damage = 16;
        public double knockback = 0.8;
        @Comment("players this close to the boss can be hit and see the extra bar")
        public double range = 40;

        @CustomKey("attack-gap-seconds")
        @Comment("The rider keeps using Bolt Volley (Spear Rush on foot) during it, with this pause in between.")
        public double attackGapSeconds = 3;

        @CustomKey("golden-hits")
        @Comment("golden ravagers to hit in total. Each dies to one hit, arrows count too.")
        public int goldenHits = 3;
        @CustomKey("golden-hit-message")
        @Comment("Placeholders: <hits>, <needed>")
        public String goldenHit = "<gold>A golden ravager falls! <gray><white><hits></white>/<needed>";
        @Comment("Extra boss bar. Placeholders: <hits>, <needed>, <time>")
        public String bar = "<gold>Stampede <gray>| <white><hits></white>/<needed> golden ravagers <gray>| <white><time>s";

        @CustomKey("stun-seconds")
        @Comment("if players hit enough, whoever is alive is stunned for this long...")
        public int stunSeconds = 6;
        @CustomKey("stun-damage-percent")
        @Comment("...and takes this percent of normal damage meanwhile")
        public double stunDamagePercent = 150;
        @CustomKey("heal-percent")
        @Comment("if they don't, each one still alive heals this percent of its max health")
        public double healPercent = 10;

        public String reached = "<green>The stampede breaks! <gray>They are <white>stunned</white>, attack now!";
        public String failed = "<red>The stampede is over. <gray>Whoever is left heals <white><heal>%</white>!";

        public Enrage enrage = beastmasterEnrage();
    }

    public static class BeastmasterItems extends OkaeriConfig {
        @CustomKey("beast-heart")
        @Comment("Upgrade material for power tools, and an ingredient. Can't be crafted.")
        public ItemSettings beastHeart = looksLike("minecraft:resin_clump", "HEART_OF_THE_SEA",
                "<gradient:#6b4a2b:#d9a066><bold>Beast Heart</bold></gradient>",
                List.of("<gray>Taken from the War Beast. Still warm.",
                        "<gray>Used to upgrade <white>power tools<gray>",
                        "<gray>and to craft a <#d9a066>Hunter's Charm</#d9a066> or <#d9a066>Beast Whistle</#d9a066>.",
                        "",
                        "<dark_gray>Cannot be crafted."));

        @CustomKey("thick-hide")
        @Comment("Dropped by the Wolf Pack. Used to craft the Hunter's Charm and the Beast Whistle.")
        public ItemSettings thickHide = looksLike("minecraft:leather", "PRISMARINE_SHARD",
                "<gradient:#6b4a2b:#d9a066>Thick Hide</gradient>",
                List.of("<gray>Skinned from a War Wolf.",
                        "<gray>Used to craft a <#d9a066>Hunter's Charm</#d9a066> or <#d9a066>Beast Whistle</#d9a066>."));

        @CustomKey("hide-drop")
        public ScrapDrop hideDrop = new ScrapDrop();

        @CustomKey("hunters-charm")
        @Comment("Works while it's in the offhand. Placeholder: <percent>")
        public ItemSettings huntersCharm = looksLike("minecraft:rabbit_foot", "PRISMARINE_CRYSTALS",
                "<gradient:#6b4a2b:#d9a066><bold>Hunter's Charm</bold></gradient>",
                List.of("<gray>While in your <white>offhand</white>:",
                        "<dark_gray>• <green>-<percent>%</green> <gray>damage from boss minions",
                        "",
                        "<dark_gray>No effect on players or bosses."));

        public Charm charm = new Charm();

        @CustomKey("beast-whistle")
        @Comment("Right-click to call a tiny ravager that follows you, and again to send it away. Only cosmetic.")
        public ItemSettings beastWhistle = looksLike("minecraft:goat_horn", "PRISMARINE_CRYSTALS",
                "<gradient:#6b4a2b:#d9a066><bold>Beast Whistle</bold></gradient>",
                List.of("<gray>Right-click to call or dismiss",
                        "<gray>your own <white>tiny ravager</white>.",
                        "",
                        "<dark_gray>It hides during fights."));

        public Whistle whistle = new Whistle();

        @CustomKey("beastmaster-trophy")
        @Comment("Cosmetic head for the winners. Placeholders: <player>, <place>, <damage>, <date>")
        public ItemSettings beastmasterTrophy = new ItemSettings("PLAYER_HEAD",
                "<gradient:#3f7d3a:#b6e36b><bold>Beastmaster Trophy</bold></gradient>",
                List.of("<gray>Slayer: <yellow><player>",
                        "<gray>Place: <white>#<place> <gray>with <white><damage></white> damage",
                        "<gray>Date: <white><date>"));

        @CustomKey("trophy-date-format")
        public String trophyDateFormat = "yyyy-MM-dd";

        public BeastmasterRecipes recipes = new BeastmasterRecipes();
    }

    public static class Charm extends OkaeriConfig {
        @CustomKey("damage-reduction-percent")
        @Comment("less damage from the minions of every boss")
        public double damageReductionPercent = 15;
    }

    public static class Whistle extends OkaeriConfig {
        @Comment("size of the pet. 1.0 is a normal ravager.")
        public double scale = 0.3;
        @CustomKey("pet-name")
        @Comment("shown when looking at it. \"\" = none. Placeholder: <player>")
        public String petName = "<#d9a066><player>'s Little Beast";
        @CustomKey("follow-distance")
        @Comment("it walks up to you when it's farther away than this")
        public double followDistance = 3;
        @CustomKey("hide-in-fight-seconds")
        @Comment("it hides for this long after you hit something or get hit, so it can't get in the way")
        public int hideInFightSeconds = 10;
        @CustomKey("hide-near-villagers")
        @Comment("villagers are scared of ravagers, even tiny ones")
        public boolean hideNearVillagers = true;
        @CustomKey("called-message")
        public String calledMessage = "<gray>Your <#d9a066>Little Beast</#d9a066> comes running.";
        @CustomKey("dismissed-message")
        public String dismissedMessage = "<gray>Your <#d9a066>Little Beast</#d9a066> trots off.";
    }

    public static class BeastmasterRecipes extends OkaeriConfig {
        @Comment("Crafting recipes from Thick Hide and a Beast Heart. Changes apply on /boss reload.")
        public boolean enabled = true;
        @CustomKey("hunters-charm")
        @Comment("a Beast Heart surrounded by Thick Hide")
        public boolean huntersCharm = true;
        @CustomKey("beast-whistle")
        @Comment("a Goat Horn with a Beast Heart above it, surrounded by Thick Hide")
        public boolean beastWhistle = true;
    }

    private static Enrage beastmasterEnrage() {
        Enrage enrage = new Enrage();
        enrage.message = "<red><bold>Enraged!</bold> <gray>The attacks come faster now.";
        return enrage;
    }

    private static Schedule beastmasterSchedule() {
        Schedule schedule = new Schedule();
        schedule.everyHours = 14;
        return schedule;
    }

    private static Boss beastmasterBoss() {
        Boss boss = new Boss();
        boss.name = "<gradient:#3f7d3a:#b6e36b><bold>Beastmaster</bold></gradient>";
        boss.health = 4000;
        boss.hitSounds = List.of("entity.pillager.hurt:1.2:0.7", "entity.player.attack.strong:0.8:0.8");
        boss.critSounds = List.of("entity.player.attack.crit:1.0:0.8");
        boss.scale = 1.6;
        boss.attackDamage = 16;
        boss.movementSpeed = 0.28;
        return boss;
    }

    private static Rewards beastmasterRewards() {
        Rewards rewards = new Rewards();
        rewards.itemChances = beastmasterChances();
        return rewards;
    }

    private static Map<String, List<Double>> beastmasterChances() {
        Map<String, List<Double>> chances = new LinkedHashMap<>();
        chances.put("beast_heart", List.of(1.0, 0.25, 0.25));
        chances.put("beastmaster_trophy", List.of(1.0, 0.0, 0.0));
        chances.put("beast_whistle", List.of(0.1, 0.05, 0.03));
        return chances;
    }

    private static Hud beastmasterHud() {
        Hud hud = new Hud();
        hud.bar = "<boss> <gray>| <red>❤ <health></red><gray>/<max> <gray>| <yellow>⚔ <damage>";
        hud.slaveNameTag = "<gray>War Wolf <dark_gray>| <red>❤ <white><health><gray>/<max>";
        hud.scoreboard.title = "&#b6e36b&lBEASTMASTER";
        List<String> lines = new ArrayList<>(hud.scoreboard.lines.stream().map(line -> line.replace("%titan_", "%bosses_")).toList());
        lines.set(1, "&fRider: &c%bosses_rider_health%&7/%bosses_rider_max%");
        lines.add(2, "&fBeast: &c%bosses_beast_health%&7/%bosses_beast_max%");
        hud.scoreboard.lines = List.copyOf(lines);
        return hud;
    }

    private static Messages beastmasterMessages() {
        Messages messages = new Messages();
        messages.start = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>has risen at <white><spawn></white> <gray>(<white><x>, <y>, <z></white>)!",
                "<gray>He rides a <#d9a066>giant ravager</#d9a066>, and <white>both</white> must die. Top damage earns <yellow>Boss Keys</yellow> and a <#d9a066>Beast Heart</#d9a066>.",
                "");
        messages.killed = List.of("", "<boss> <gray>and his beast have been slain!");
        messages.escaped = List.of("<boss> <gray>gave up the hunt and left. No rewards were given.");
        messages.rising = List.of(
                "",
                "<gray><bold>WORLD BOSS</bold> <boss> <gray>is rising in <white><world></white> at <white><spawn></white>!",
                "<gray>He arrives in <white><delay></white> seconds. <click:run_command:'/boss join beastmaster'><hover:show_text:'<gray>Teleport to the arena'><green><bold>[CLICK TO JOIN]</bold></green></hover></click>",
                "");
        messages.deathMessages = beastmasterDeathMessages();
        return messages;
    }

    private static Map<String, String> beastmasterDeathMessages() {
        Map<String, String> messages = new LinkedHashMap<>();
        messages.put("melee", "<red>☠</red> <white><player></white> <gray>was run through by <boss><gray>.");
        messages.put("beast", "<red>☠</red> <white><player></white> <gray>was mauled by <boss><gray>'s <#d9a066>beast</#d9a066>.");
        messages.put("war-wolf", "<red>☠</red> <white><player></white> <gray>was torn apart by a <white>War Wolf</white><gray>.");
        messages.put("trample", "<red>☠</red> <white><player></white> <gray>was trampled by <boss><gray>'s <#d9a066>beast</#d9a066>.");
        messages.put("roar", "<red>☠</red> <white><player></white> <gray>was blown away by the <#d9a066>beast</#d9a066><gray>'s <white>Roar</white>.");
        messages.put("bolt-volley", "<red>☠</red> <white><player></white> <gray>was shot by <boss><gray>.");
        messages.put("spear-rush", "<red>☠</red> <white><player></white> <gray>was skewered by <boss><gray>'s <white>Spear Rush</white>.");
        messages.put("stampede", "<red>☠</red> <white><player></white> <gray>was run over by the <gold>Stampede</gold><gray>.");
        messages.put("rampage", "<red>☠</red> <white><player></white> <gray>was flattened by the Rabid <#d9a066>beast</#d9a066><gray>.");
        return messages;
    }

    private static Map<String, SpawnPoint> defaultSpawns() {
        Map<String, SpawnPoint> defaults = new LinkedHashMap<>();
        defaults.put("spawn", new SpawnPoint("world", 0.5, 64, 0.5));
        return defaults;
    }
}
