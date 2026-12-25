package net.playjfg.bosses.item;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.ReactorSettings;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every custom boss item. The id is what gets stored in jfg:item_id, so one that changes has to stay known (see BY_ID).
 * titan_stand is the Shards Reactor, and the armor pieces of all bosses are titan_*, because that's what they were called first.
 */
public enum BossItemType {
    TITANS_HEART("titans_heart", Material.BEACON),
    TITANIUM_PLATING("titanium_plating", Material.IRON_INGOT),
    TITANIUM_SCRAP("titanium_scrap", Material.IRON_NUGGET),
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
    BLOODSTONE("bloodstone", Material.HEART_OF_THE_SEA),
    BLOOD_SHARD("blood_shard", Material.PRISMARINE_SHARD),
    REAVERS_WHETSTONE("reavers_whetstone", Material.PRISMARINE_CRYSTALS),
    BEAST_HEART("beast_heart", Material.HEART_OF_THE_SEA),
    THICK_HIDE("thick_hide", Material.PRISMARINE_SHARD),
    HUNTERS_CHARM("hunters_charm", Material.PRISMARINE_CRYSTALS),
    BEAST_WHISTLE("beast_whistle", Material.PRISMARINE_CRYSTALS),
    SUMMONING_EYE("summoning_eye", Material.HEAVY_CORE);

    private static final List<String> IDS = Arrays.stream(values()).map(BossItemType::id).toList();
    private static final Map<String, BossItemType> BY_ID = new HashMap<>();

    static {
        for (BossItemType type : values()) BY_ID.put(type.id, type);
        for (String before : List.of("titan_summoning_core", "boss_summoning_core")) BY_ID.put(before, SUMMONING_EYE);
    }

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
            case TITANIUM_SCRAP -> items.titaniumScrap;
            case SUMMONING_EYE -> config.customItems.general.summoningEye;
            case TITANIUM_BANNER_HAT -> items.titaniumBannerHat;
            case TITAN_STAND -> config.customItems.general.shardsReactor;
            case TITAN_HELMET -> config.frostWarden.items.wardenHelmet;
            case TITAN_CHESTPLATE -> items.titanChestplate;
            case TITAN_LEGGINGS -> config.bloodReaver.items.reaverLeggings;
            case TITAN_BOOTS -> config.beastmaster.items.beastmasterBoots;
            case FROST_EMBER -> config.frostWarden.items.frostEmber;
            case FROZEN_CORE -> config.frostWarden.items.frozenCore;
            case FROST_SHARD -> config.frostWarden.items.frostShard;
            case FROST_LANTERN -> config.frostWarden.items.frostLantern;
            case BLOODSTONE -> config.bloodReaver.items.bloodstone;
            case BLOOD_SHARD -> config.bloodReaver.items.bloodShard;
            case REAVERS_WHETSTONE -> config.bloodReaver.items.reaversWhetstone;
            case BEAST_HEART -> config.beastmaster.items.beastHeart;
            case THICK_HIDE -> config.beastmaster.items.thickHide;
            case HUNTERS_CHARM -> config.beastmaster.items.huntersCharm;
            case BEAST_WHISTLE -> config.beastmaster.items.beastWhistle;
        };
    }

    /** Shards per minute this item adds to a Shards Reactor, or 0 if it isn't a generator part. */
    public int generatorRate(@NotNull ReactorSettings generator) {
        return switch (this) {
            case TITAN_STAND -> generator.standRate;
            case TITAN_HELMET -> generator.helmetRate;
            case TITAN_CHESTPLATE -> generator.chestplateRate;
            case TITAN_LEGGINGS -> generator.leggingsRate;
            case TITAN_BOOTS -> generator.bootsRate;
            default -> 0;
        };
    }

    /** The armor pieces that fit in a Shards Reactor. */
    public boolean isArmor() {
        return isGeneratorPart() && this != TITAN_STAND;
    }

    /** "pattern:material" of the trim it's worn with, "" if none. */
    public @NotNull String trim(@NotNull BossesConfig config) {
        String trim = switch (this) {
            case TITAN_HELMET -> config.frostWarden.items.wardenHelmetTrim;
            case TITAN_CHESTPLATE -> config.titan.items.titanChestplateTrim;
            case TITAN_LEGGINGS -> config.bloodReaver.items.reaverLeggingsTrim;
            case TITAN_BOOTS -> config.beastmaster.items.beastmasterBootsTrim;
            default -> "";
        };
        return trim == null ? "" : trim;
    }

    public boolean isGeneratorPart() {
        return this == TITAN_STAND || this == TITAN_HELMET || this == TITAN_CHESTPLATE
                || this == TITAN_LEGGINGS || this == TITAN_BOOTS;
    }

    public static @Nullable BossItemType fromId(@Nullable String id) {
        return id == null ? null : BY_ID.get(id.toLowerCase(Locale.ROOT));
    }

    public static @NotNull List<String> ids() {
        return IDS;
    }
}
