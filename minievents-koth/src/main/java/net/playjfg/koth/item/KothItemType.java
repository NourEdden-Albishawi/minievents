package net.playjfg.koth.item;

import net.playjfg.koth.config.KothConfig;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Every custom KoTH item. The id is what gets stored in jfg:item_id, so never rename one.
 */
public enum KothItemType {
    KOTH_SHARD("koth_shard", Material.PRISMARINE_SHARD),
    KOTH_SUMMONER("koth_summoner", Material.BLAZE_POWDER),
    KOTH_ANCHOR("koth_anchor", Material.RESPAWN_ANCHOR),
    REPAIR_RUNE("repair_rune", Material.NAUTILUS_SHELL),
    CONQUEROR_RATION("conqueror_ration", Material.GOLDEN_CARROT),
    SOULBOUND_SIGIL("soulbound_sigil", Material.ECHO_SHARD),
    HILLFLARE("hillflare", Material.FIREWORK_ROCKET),
    BOUNTY_HORN("bounty_horn", Material.GOAT_HORN),
    KOTH_TROPHY("koth_trophy", Material.PLAYER_HEAD);

    private static final List<String> IDS = Arrays.stream(values()).map(KothItemType::id).toList();

    private final String id;
    private final Material fallbackMaterial;

    KothItemType(@NotNull String id, @NotNull Material fallbackMaterial) {
        this.id = id;
        this.fallbackMaterial = fallbackMaterial;
    }

    public @NotNull String id() {
        return id;
    }

    /** Used when the material in config.yml is missing or not an item. */
    public @NotNull Material fallbackMaterial() {
        return fallbackMaterial;
    }

    /** This item's section of config.yml. */
    public @NotNull KothConfig.ItemSettings settings(@NotNull KothConfig config) {
        KothConfig.Items items = config.items;
        return switch (this) {
            case KOTH_SHARD -> items.kothShard;
            case KOTH_SUMMONER -> items.kothSummoner;
            case KOTH_ANCHOR -> items.kothAnchor;
            case REPAIR_RUNE -> items.repairRune;
            case CONQUEROR_RATION -> items.conquerorRation;
            case SOULBOUND_SIGIL -> items.soulboundSigil;
            case HILLFLARE -> items.hillflare;
            case BOUNTY_HORN -> items.bountyHorn;
            case KOTH_TROPHY -> items.kothTrophy;
        };
    }

    public static @Nullable KothItemType fromId(@Nullable String id) {
        if (id == null) return null;
        for (KothItemType type : values()) {
            if (type.id.equalsIgnoreCase(id)) return type;
        }
        return null;
    }

    public static @NotNull List<String> ids() {
        return IDS;
    }
}
