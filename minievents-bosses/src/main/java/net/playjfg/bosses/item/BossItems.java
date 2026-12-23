package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.message.MessageService;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Registry;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.BannerMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Builds the boss items from the config files and reads their tags back. Other JFG plugins only need
 * the shared jfg:item_id key (for example "titans_heart" for the power tool upgrades).
 */
public final class BossItems {

    /** Same key the KoTH items use, so JFGTools can read every custom item the same way. */
    public static final NamespacedKey ITEM_ID = new NamespacedKey("jfg", "item_id");
    /** On a chestplate that has Titanium Plating applied. */
    public static final NamespacedKey PLATED = new NamespacedKey("bosses", "titanium_plated");
    /** On a sword or axe sharpened with a Reaver's Whetstone. */
    public static final NamespacedKey SHARPENED = new NamespacedKey("bosses", "reaver_sharpened");

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;

    public BossItems(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    // ---- Building ----

    public @NotNull ItemStack create(@NotNull BossItemType type) {
        if (type.isTrophy()) return createTrophy(type, "-", 1, "0");
        BossesConfig.Items items = config.get().titan.items;
        if (type == BossItemType.TITANIUM_PLATING) {
            return build(type, TagResolver.resolver(
                    Placeholder.unparsed("reduction", trim(items.plating.damageReductionPercent)),
                    Placeholder.unparsed("reflect", trim(items.plating.reflectPercent))));
        }
        if (type == BossItemType.TITAN_SUMMONING_CORE) {
            return build(type, Placeholder.unparsed("distance", trim(items.summoning.maxDistance)));
        }
        BossesConfig.WardenItems warden = config.get().frostWarden.items;
        if (type == BossItemType.FROST_LANTERN) {
            ItemStack lantern = build(type, Placeholder.unparsed("percent", trim(warden.lantern.frostbitePercent)));
            lantern.editMeta(meta -> meta.setMaxStackSize(1));
            return lantern;
        }
        if (type == BossItemType.COOLANT_CELL) {
            return build(type, Placeholder.unparsed("bonus", trim(warden.coolant.bonusPercent)));
        }
        if (type == BossItemType.REAVERS_WHETSTONE) {
            return build(type, Placeholder.unparsed("bonus", trim(config.get().bloodReaver.items.whetstone.bonusPercent)));
        }
        if (type == BossItemType.HUNTERS_CHARM || type == BossItemType.BEAST_WHISTLE) {
            ItemStack single = build(type, Placeholder.unparsed("percent", trim(config.get().beastmaster.items.charm.damageReductionPercent)));
            single.editMeta(meta -> meta.setMaxStackSize(1));
            return single;
        }
        if (type.isGeneratorPart()) {
            ItemStack part = build(type, Placeholder.unparsed("rate", String.valueOf(type.generatorRate(items.generator))));
            if (type == BossItemType.TITAN_STAND) part.editMeta(meta -> meta.setMaxStackSize(1));
            return part;
        }
        if (type == BossItemType.TITANIUM_BANNER_HAT) {
            ItemStack hat = build(type, TagResolver.empty());
            hat.editMeta(meta -> {
                if (meta instanceof BannerMeta banner) banner.setPatterns(patterns(items.bannerPatterns));
                // Wearable on the head like a helmet, no armor points.
                EquippableComponent equippable = meta.getEquippable();
                equippable.setSlot(EquipmentSlot.HEAD);
                meta.setEquippable(equippable);
                meta.setMaxStackSize(1);
            });
            return hat;
        }
        return build(type, TagResolver.empty());
    }

    /** Reads "pattern:color" entries. Bad entries are skipped. */
    private @NotNull List<Pattern> patterns(@NotNull List<String> entries) {
        Registry<PatternType> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.BANNER_PATTERN);
        List<Pattern> patterns = new ArrayList<>();
        for (String entry : entries) {
            String[] parts = entry.trim().toLowerCase(Locale.ROOT).split(":");
            if (parts.length != 2) continue;
            NamespacedKey key = NamespacedKey.fromString(parts[0]);
            PatternType pattern = key == null ? null : registry.get(key);
            DyeColor color;
            try {
                color = DyeColor.valueOf(parts[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                color = null;
            }
            if (pattern == null || color == null) {
                plugin.getLogger().warning("Unknown banner pattern entry '" + entry + "' in items.banner-patterns of bosses/titan.yml");
                continue;
            }
            patterns.add(new Pattern(color, pattern));
        }
        return patterns;
    }

    /** A trophy head stamped with the player, their place, damage and today's date. */
    public @NotNull ItemStack createTrophy(@NotNull BossItemType type, @NotNull String playerName, int place, @NotNull String damage) {
        BossesConfig all = config.get();
        String dateFormat = switch (type) {
            case WARDEN_TROPHY -> all.frostWarden.items.trophyDateFormat;
            case REAVER_TROPHY -> all.bloodReaver.items.trophyDateFormat;
            case BEASTMASTER_TROPHY -> all.beastmaster.items.trophyDateFormat;
            default -> all.titan.items.trophyDateFormat;
        };
        ItemStack trophy = build(type, TagResolver.resolver(
                Placeholder.unparsed("player", playerName),
                Placeholder.unparsed("place", String.valueOf(place)),
                Placeholder.unparsed("damage", damage),
                Placeholder.unparsed("date", today(dateFormat))));
        trophy.editMeta(meta -> {
            meta.setMaxStackSize(1);
            // Only online players, so this never blocks on a profile lookup.
            Player owner = Bukkit.getPlayerExact(playerName);
            if (owner != null && meta instanceof SkullMeta skull) skull.setPlayerProfile(owner.getPlayerProfile());
        });
        return trophy;
    }

    private @NotNull ItemStack build(@NotNull BossItemType type, @NotNull TagResolver resolver) {
        BossesConfig.ItemSettings settings = type.settings(config.get());
        Material material = Material.matchMaterial(settings.material);
        if (material == null || !material.isItem() || material.isAir()) material = type.fallbackMaterial();

        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(line(settings.displayName, resolver));
            List<Component> lore = new ArrayList<>(settings.lore.size());
            for (String text : settings.lore) lore.add(line(text, resolver));
            meta.lore(lore);
            if (settings.glow) meta.setEnchantmentGlintOverride(true);
            NamespacedKey model = settings.itemModel == null || settings.itemModel.isBlank()
                    ? null
                    : NamespacedKey.fromString(settings.itemModel.trim());
            if (model != null) meta.setItemModel(model);
            meta.getPersistentDataContainer().set(ITEM_ID, PersistentDataType.STRING, type.id());
        });
        return stack;
    }

    /** The item's display name as configured, for messages. */
    public @NotNull Component name(@NotNull BossItemType type) {
        return MessageService.parse(type.settings(config.get()).displayName);
    }

    // ---- Reading ----

    public static @Nullable BossItemType typeOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return BossItemType.fromId(stack.getPersistentDataContainer().get(ITEM_ID, PersistentDataType.STRING));
    }

    public static boolean is(@Nullable ItemStack stack, @NotNull BossItemType type) {
        return typeOf(stack) == type;
    }

    // ---- Titanium Plating ----

    public static boolean isPlated(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getPersistentDataContainer().has(PLATED);
    }

    public void applyPlating(@NotNull ItemStack chestplate) {
        BossesConfig.Plating plating = config.get().titan.items.plating;
        chestplate.editMeta(meta -> {
            meta.getPersistentDataContainer().set(PLATED, PersistentDataType.BYTE, (byte) 1);
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(line(plating.loreLine, TagResolver.empty()));
            meta.lore(lore);
        });
    }

    // ---- Reaver's Whetstone ----

    public static boolean isSharpened(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getPersistentDataContainer().has(SHARPENED);
    }

    public void sharpen(@NotNull ItemStack weapon) {
        BossesConfig.Whetstone whetstone = config.get().bloodReaver.items.whetstone;
        weapon.editMeta(meta -> {
            meta.getPersistentDataContainer().set(SHARPENED, PersistentDataType.BYTE, (byte) 1);
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(line(whetstone.loreLine, Placeholder.unparsed("bonus", trim(whetstone.bonusPercent))));
            meta.lore(lore);
        });
    }

    // ---- Giving ----

    /** Gives copies on the player's own thread. What doesn't fit drops at their feet. */
    public void give(@NotNull Player player, @NotNull ItemStack item, int amount) {
        player.getScheduler().run(plugin, task -> {
            int perStack = Math.max(1, item.getMaxStackSize());
            int left = amount;
            while (left > 0) {
                ItemStack part = item.asQuantity(Math.min(perStack, left));
                left -= part.getAmount();
                for (ItemStack overflow : player.getInventory().addItem(part).values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), overflow);
                }
            }
        }, null);
    }

    // ---- Text ----

    private static @NotNull Component line(@NotNull String miniMessage, @NotNull TagResolver resolver) {
        return MessageService.parse(miniMessage, resolver).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private static @NotNull String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static @NotNull String today(@NotNull String pattern) {
        try {
            return LocalDate.now().format(DateTimeFormatter.ofPattern(pattern));
        } catch (IllegalArgumentException ex) {
            return LocalDate.now().toString();
        }
    }
}
