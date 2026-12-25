package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Exclude;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Header;

import java.util.List;

/** custom-items.yml: every custom item. The bosses' own item settings point into this, see {@link BossesConfig#linkItems}. */
@Header("Every custom item, one section per boss. Each is tagged jfg:item_id = <id> so other plugins can read it.")
@Header("The messages about them are in messages.yml. Changes apply on /boss reload.")
public class CustomItems extends OkaeriConfig {

    @Comment("Items that don't belong to one boss.")
    public General general = new General();

    public BossesConfig.Items titan = new BossesConfig.Items();
    @CustomKey("frost-warden")
    public BossesConfig.WardenItems frostWarden = new BossesConfig.WardenItems();
    @CustomKey("blood-reaver")
    public BossesConfig.ReaverItems bloodReaver = new BossesConfig.ReaverItems();
    public BossesConfig.BeastmasterItems beastmaster = new BossesConfig.BeastmasterItems();

    @CustomKey("cannot-place")
    @Exclude @Text
    public String cannotPlace = "<red>Boss items can't be placed.";

    public static class General extends OkaeriConfig {
        @CustomKey("summoning-eye")
        @Comment({"Right-click opens the menu to choose a boss (menus.boss-summoning in config.yml).",
                "It only looks like an Eye of Ender (item-model), so it can't be thrown or put in an End Portal by accident."})
        public BossesConfig.ItemSettings summoningEye = BossesConfig.looksLike("minecraft:ender_eye", "HEAVY_CORE",
                "<gradient:#ff6b6b:#e8f4ff><bold>Summoning Eye</bold></gradient>",
                List.of("<gray>Right-click to choose a <white>world boss",
                        "<gray>and awaken it at its arena.",
                        "",
                        "<dark_gray>Single use."));

        public Summoning summoning = new Summoning();

        @CustomKey("shards-reactor")
        @Comment({"Place it and put boss armor in its menu to generate shards. Every boss has one piece of that armor.",
                "How much it makes is set in shards-reactor.yml. Placeholder: <rate>"})
        public BossesConfig.ItemSettings shardsReactor = new BossesConfig.ItemSettings("ARMOR_STAND",
                "<gradient:#8e9aa6:#e8f4ff><bold>Shards Reactor</bold></gradient>",
                List.of("<gray>Generates <aqua><rate> shards</aqua><gray>/min on its own.",
                        "<gray>Put <white>boss armor</white> in it for more.",
                        "",
                        "<dark_gray>Right-click to open it."));

        public Recipes recipes = new Recipes();
    }

    public static class Summoning extends OkaeriConfig {
        @CustomKey("max-distance")
        @Comment({"How close to one of the boss's arenas the player must be. 0 = it works anywhere.",
                "The boss always rises at its arena, never where the player stands."})
        public double maxDistance = 0;
    }

    public static class Recipes extends OkaeriConfig {
        @Comment("Crafting recipes. Changes apply on /boss reload.")
        public boolean enabled = true;
        @CustomKey("summoning-eye")
        @Comment({"a Nether Star in the middle, the heart of every boss around it (Titan's Heart, Frozen Core, Bloodstone, Beast Heart)",
                "and a minion drop of every boss in the corners (Titanium Scrap, Frost Shard, Blood Shard, Thick Hide)"})
        public boolean summoningEye = true;
        @CustomKey("shards-reactor")
        @Comment("Titanium Scrap and a Titan's Heart")
        public boolean shardsReactor = true;
    }
}
