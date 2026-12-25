package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.message.MessageService;
import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Registry;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.BannerMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
        return current(type).clone();
    }

    private @NotNull ItemStack make(@NotNull BossItemType type) {
        BossesConfig.Items items = config.get().titan.items;
        if (type == BossItemType.TITANIUM_PLATING) {
            return build(type, TagResolver.resolver(
                    Placeholder.unparsed("reduction", trim(items.plating.damageReductionPercent)),
                    Placeholder.unparsed("reflect", trim(items.plating.reflectPercent))));
        }
        BossesConfig.WardenItems warden = config.get().frostWarden.items;
        if (type == BossItemType.FROST_LANTERN) {
            ItemStack lantern = build(type, Placeholder.unparsed("percent", trim(warden.lantern.frostbitePercent)));
            lantern.editMeta(meta -> meta.setMaxStackSize(1));
            return lantern;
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
            ItemStack part = build(type, Placeholder.unparsed("rate", String.valueOf(type.generatorRate(config.get().reactor))));
            if (type == BossItemType.TITAN_STAND) part.editMeta(meta -> meta.setMaxStackSize(1));
            else dress(part, type);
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

    /**
     * How a piece of armor looks when it's worn. Everyone sees the trim. The dye is a mark for the resource pack: iron
     * can't be dyed, so nothing shows without it, but the pack gives dyed iron armor its own texture.
     */
    @SuppressWarnings("UnstableApiUsage")
    private void dress(@NotNull ItemStack piece, @NotNull BossItemType type) {
        ArmorTrim trim = armorTrim(type.trim(config.get()));
        piece.editMeta(meta -> {
            if (meta instanceof ArmorMeta armor && !armor.hasTrim()) armor.setTrim(trim); // players can put on their own
            meta.addItemFlags(ItemFlag.HIDE_ARMOR_TRIM, ItemFlag.HIDE_DYE);
        });
        if (piece.getType().name().startsWith("IRON_")) piece.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(Color.WHITE));
    }

    private @Nullable ArmorTrim armorTrim(@NotNull String entry) {
        if (entry.isBlank()) return null;
        String[] parts = entry.trim().toLowerCase(Locale.ROOT).split(":");
        NamespacedKey pattern = NamespacedKey.fromString(parts[0]), material = parts.length == 2 ? NamespacedKey.fromString(parts[1]) : null;
        TrimPattern foundPattern = pattern == null ? null : RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN).get(pattern);
        TrimMaterial foundMaterial = material == null ? null : RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL).get(material);
        if (foundPattern != null && foundMaterial != null) return new ArmorTrim(foundMaterial, foundPattern);
        plugin.getLogger().warning("Unknown armor trim '" + entry + "' in custom-items.yml. It has to be pattern:material, like flow:diamond");
        return null;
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
                plugin.getLogger().warning("Unknown banner pattern entry '" + entry + "' in titan.banner-patterns of custom-items.yml");
                continue;
            }
            patterns.add(new Pattern(color, pattern));
        }
        return patterns;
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

    // ---- Items from before an update ----

    /** Names these had before they were renamed. A name that a player gave one stays. */
    private static final Set<String> OLD_NAMES = Set.of("Titan Stand", "Titan Reactor", "Titan Helmet", "Titan Leggings", "Titan Boots",
            "Titan Summoning Core", "Boss Summoning Core");

    /** What every item looks like now, for the settings they were made from. */
    private record Current(@NotNull BossesConfig config, @NotNull Map<BossItemType, ItemStack> items) {}

    private volatile @Nullable Current current;

    private @NotNull ItemStack current(@NotNull BossItemType type) {
        BossesConfig now = config.get();
        Current known = current;
        if (known == null || known.config != now) current = known = new Current(now, new ConcurrentHashMap<>());
        return known.items.computeIfAbsent(type, this::make);
    }

    /**
     * Gives an item made by an older version, or with older settings, today's description and look. Otherwise it
     * wouldn't stack with new ones or work in recipes. Enchantments, damage and Titanium Plating stay.
     *
     * @return true if it changed
     */
    public boolean refresh(@Nullable ItemStack stack) {
        BossItemType type = typeOf(stack);
        if (type == null) return false;
        ItemStack wanted = current(type);
        if (wanted.isSimilar(stack)) return false; // the usual case, on every closed inventory
        List<Component> lore = wanted.lore() == null ? new ArrayList<>() : new ArrayList<>(wanted.lore());
        List<Component> had = stack.lore() == null ? List.of() : stack.lore();
        if (isPlated(stack) && !had.isEmpty()) lore.add(had.getLast());
        boolean look = type.isArmor() && (missing(stack, wanted, DataComponentTypes.TRIM) || missing(stack, wanted, DataComponentTypes.DYED_COLOR));
        Component name = stack.getItemMeta().displayName();
        boolean rename = name != null && OLD_NAMES.contains(PlainTextComponentSerializer.plainText().serialize(name));
        boolean retag = !type.id().equals(stack.getPersistentDataContainer().get(ITEM_ID, PersistentDataType.STRING));
        NamespacedKey model = model(wanted);
        boolean remodel = !Objects.equals(model, model(stack));
        if (!look && !rename && !retag && !remodel && lore.equals(had)) return false;

        stack.editMeta(meta -> {
            meta.lore(lore);
            if (remodel) meta.setItemModel(model);
            if (rename) meta.displayName(wanted.getItemMeta().displayName());
            if (retag) meta.getPersistentDataContainer().set(ITEM_ID, PersistentDataType.STRING, type.id());
        });
        if (look) dress(stack, type);
        return true;
    }

    /** The model it was given, null if it just looks like its material. */
    private static @Nullable NamespacedKey model(@NotNull ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        return meta.hasItemModel() ? meta.getItemModel() : null;
    }

    @SuppressWarnings("UnstableApiUsage")
    private static boolean missing(@NotNull ItemStack stack, @NotNull ItemStack wanted, @NotNull DataComponentType part) {
        return wanted.hasData(part) && !stack.hasData(part);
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
        player.getScheduler().run(plugin, task -> giveNow(player, item, amount), null);
    }

    /** Like {@link #give}, but right now. Only on the player's own thread. */
    public static void giveNow(@NotNull Player player, @NotNull ItemStack item, int amount) {
        int perStack = Math.max(1, item.getMaxStackSize());
        int left = amount;
        while (left > 0) {
            ItemStack part = item.asQuantity(Math.min(perStack, left));
            left -= part.getAmount();
            for (ItemStack overflow : player.getInventory().addItem(part).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), overflow);
            }
        }
    }

    // ---- Text ----

    static @NotNull Component line(@NotNull String miniMessage, @NotNull TagResolver resolver) {
        return MessageService.parse(miniMessage, resolver).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private static @NotNull String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
