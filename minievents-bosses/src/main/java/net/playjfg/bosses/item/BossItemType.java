package net.playjfg.bosses.item;

import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Every custom boss item. The id is what gets stored in jfg:item_id, so never rename one.
 */
public enum BossItemType {
    TITANS_HEART("titans_heart", Material.BEACON),
    TITANIUM_PLATING("titanium_plating", Material.IRON_INGOT),
    TITAN_TROPHY("titan_trophy", Material.PLAYER_HEAD),
    TITANIUM_SCRAP("titanium_scrap", Material.IRON_NUGGET),
    TITAN_SUMMONING_CORE("titan_summoning_core", Material.HEAVY_CORE),
    TITANIUM_BANNER_HAT("titanium_banner_hat", Material.LIGHT_GRAY_BANNER),
    TITAN_STAND("titan_stand", Material.ARMOR_STAND),
    TITAN_HELMET("titan_helmet", Material.IRON_HELMET),
    TITAN_CHESTPLATE("titan_chestplate", Material.IRON_CHESTPLATE),
    TITAN_LEGGINGS("titan_leggings", Material.IRON_LEGGINGS),
    TITAN_BOOTS("titan_boots", Material.IRON_BOOTS),
    FROST_EMBER("frost_ember", Material.BLAZE_POWDER),
    FROZEN_CORE("frozen_core", Material.HEART_OF_THE_SEA),
    FROST_SHARD("frost_shard", Material.PRISMARINE_SHARD),
    FROST_LANTERN("frost_lantern", Material.PRISMARINE_CRYSTALS),
    COOLANT_CELL("coolant_cell", Material.PRISMARINE_CRYSTALS),
    WARDEN_TROPHY("warden_trophy", Material.PLAYER_HEAD),
    BLOODSTONE("bloodstone", Material.HEART_OF_THE_SEA),
    BLOOD_SHARD("blood_shard", Material.PRISMARINE_SHARD),
    REAVERS_WHETSTONE("reavers_whetstone", Material.PRISMARINE_CRYSTALS),
    REAVER_TROPHY("reaver_trophy", Material.PLAYER_HEAD),
    BEAST_HEART("beast_heart", Material.HEART_OF_THE_SEA),
    THICK_HIDE("thick_hide", Material.PRISMARINE_SHARD),
    HUNTERS_CHARM("hunters_charm", Material.PRISMARINE_CRYSTALS),
    BEAST_WHISTLE("beast_whistle", Material.PRISMARINE_CRYSTALS),
    BEASTMASTER_TROPHY("beastmaster_trophy", Material.PLAYER_HEAD);

    private static final List<String> IDS = Arrays.stream(values()).map(BossItemType::id).toList();

    private final String id;
    private final Material fallbackMaterial;

    BossItemType(@NotNull String id, @NotNull Material fallbackMaterial) {
        this.id = id;
        this.fallbackMaterial = fallbackMaterial;
    }

    public @NotNull String id() {
        return id;
    }

    public @NotNull Material fallbackMaterial() {
        return fallbackMaterial;
    }

    public @NotNull BossesConfig.ItemSettings settings(@NotNull BossesConfig config) {
        BossesConfig.Items items = config.titan.items;
        return switch (this) {
            case TITANS_HEART -> items.titansHeart;
            case TITANIUM_PLATING -> items.titaniumPlating;
            case TITAN_TROPHY -> items.titanTrophy;
            case TITANIUM_SCRAP -> items.titaniumScrap;
            case TITAN_SUMMONING_CORE -> items.titanSummoningCore;
            case TITANIUM_BANNER_HAT -> items.titaniumBannerHat;
            case TITAN_STAND -> items.titanStand;
            case TITAN_HELMET -> items.titanHelmet;
            case TITAN_CHESTPLATE -> items.titanChestplate;
            case TITAN_LEGGINGS -> items.titanLeggings;
            case TITAN_BOOTS -> items.titanBoots;
            case FROST_EMBER -> config.frostWarden.items.frostEmber;
            case FROZEN_CORE -> config.frostWarden.items.frozenCore;
            case FROST_SHARD -> config.frostWarden.items.frostShard;
            case FROST_LANTERN -> config.frostWarden.items.frostLantern;
            case COOLANT_CELL -> config.frostWarden.items.coolantCell;
            case WARDEN_TROPHY -> config.frostWarden.items.wardenTrophy;
            case BLOODSTONE -> config.bloodReaver.items.bloodstone;
            case BLOOD_SHARD -> config.bloodReaver.items.bloodShard;
            case REAVERS_WHETSTONE -> config.bloodReaver.items.reaversWhetstone;
            case REAVER_TROPHY -> config.bloodReaver.items.reaverTrophy;
            case BEAST_HEART -> config.beastmaster.items.beastHeart;
            case THICK_HIDE -> config.beastmaster.items.thickHide;
            case HUNTERS_CHARM -> config.beastmaster.items.huntersCharm;
            case BEAST_WHISTLE -> config.beastmaster.items.beastWhistle;
            case BEASTMASTER_TROPHY -> config.beastmaster.items.beastmasterTrophy;
        };
    }

    /** Shards per minute this item adds to a Titan Reactor, or 0 if it isn't a generator part. */
    public int generatorRate(@NotNull BossesConfig.Generator generator) {
        return switch (this) {
            case TITAN_STAND -> generator.standRate;
            case TITAN_HELMET -> generator.helmetRate;
            case TITAN_CHESTPLATE -> generator.chestplateRate;
            case TITAN_LEGGINGS -> generator.leggingsRate;
            case TITAN_BOOTS -> generator.bootsRate;
            default -> 0;
        };
    }

    /** Trophies carry the winner's name, place, damage and the date. */
    public boolean isTrophy() {
        return this == TITAN_TROPHY || this == WARDEN_TROPHY || this == REAVER_TROPHY || this == BEASTMASTER_TROPHY;
    }

    public boolean isGeneratorPart() {
        return this == TITAN_STAND || this == TITAN_HELMET || this == TITAN_CHESTPLATE
                || this == TITAN_LEGGINGS || this == TITAN_BOOTS;
    }

    public static @Nullable BossItemType fromId(@Nullable String id) {
        if (id == null) return null;
        for (BossItemType type : values()) {
            if (type.id.equalsIgnoreCase(id)) return type;
        }
        return null;
    }

    public static @NotNull List<String> ids() {
        return IDS;
    }
}
