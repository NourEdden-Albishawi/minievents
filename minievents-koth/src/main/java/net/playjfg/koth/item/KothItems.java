package net.playjfg.koth.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Builds the custom KoTH items from config.yml and reads their tags back.
 * Other plugins only need the shared jfg:item_id key to recognise them.
 */
public final class KothItems {

    /** Shared with other JFG plugins (JFGTools reads "koth_anchor" from here). */
    public static final NamespacedKey ITEM_ID = new NamespacedKey("jfg", "item_id");
    public static final NamespacedKey RATION_CHARGES = new NamespacedKey("koth", "ration_charges");
    public static final NamespacedKey SOULBOUND = new NamespacedKey("koth", "soulbound");

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final Plugin plugin;
    private final Supplier<KothConfig> config;

    public KothItems(@NotNull Plugin plugin, @NotNull Supplier<KothConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    // ---- Building ----

    public @NotNull ItemStack create(@NotNull KothItemType type) {
        if (type == KothItemType.KOTH_TROPHY) return createTrophy("-", null);
        if (type == KothItemType.CONQUEROR_RATION) {
            ItemStack ration = build(type, TagResolver.empty());
            setRationCharges(ration, Math.max(1, config.get().itemOptions.rationCharges));
            return ration;
        }
        return build(type, TagResolver.empty());
    }

    /** A trophy stamped with the winner, the hill (MiniMessage, null = config default) and today's date. */
    public @NotNull ItemStack createTrophy(@NotNull String playerName, @Nullable String hill) {
        KothConfig.ItemOptions options = config.get().itemOptions;
        TagResolver stamps = TagResolver.resolver(
                Placeholder.unparsed("player", playerName),
                Placeholder.parsed("hill", hill != null ? hill : options.trophyDefaultHill),
                Placeholder.unparsed("date", today(options.trophyDateFormat))
        );
        ItemStack trophy = build(KothItemType.KOTH_TROPHY, stamps);
        trophy.editMeta(meta -> {
            meta.setMaxStackSize(1);
            // Only online players, so this never blocks on a profile lookup.
            Player owner = Bukkit.getPlayerExact(playerName);
            if (owner != null && meta instanceof SkullMeta skull) skull.setPlayerProfile(owner.getPlayerProfile());
        });
        return trophy;
    }

    private @NotNull ItemStack build(@NotNull KothItemType type, @NotNull TagResolver resolver) {
        KothConfig.ItemSettings settings = type.settings(config.get());
        ItemStack stack = new ItemStack(material(type, settings));
        stack.editMeta(meta -> {
            meta.displayName(line(settings.displayName, resolver));
            meta.lore(lines(settings.lore, resolver));
            if (settings.glow) meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(ITEM_ID, PersistentDataType.STRING, type.id());
        });
        return stack;
    }

    private static @NotNull Material material(@NotNull KothItemType type, @NotNull KothConfig.ItemSettings settings) {
        Material material = Material.matchMaterial(settings.material);
        return material != null && material.isItem() && !material.isAir() ? material : type.fallbackMaterial();
    }

    // ---- Reading ----

    /** Which KoTH item this is, or null for anything else. */
    public static @Nullable KothItemType typeOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return KothItemType.fromId(stack.getPersistentDataContainer().get(ITEM_ID, PersistentDataType.STRING));
    }

    public static boolean is(@Nullable ItemStack stack, @NotNull KothItemType type) {
        return typeOf(stack) == type;
    }

    // ---- Conqueror's Ration ----

    public int rationCharges(@NotNull ItemStack stack) {
        Integer charges = stack.getPersistentDataContainer().get(RATION_CHARGES, PersistentDataType.INTEGER);
        return charges != null ? charges : Math.max(1, config.get().itemOptions.rationCharges);
    }

    /** Stores the charges and rewrites the lore so <charges> shows the new number. */
    public void setRationCharges(@NotNull ItemStack stack, int charges) {
        List<String> lore = KothItemType.CONQUEROR_RATION.settings(config.get()).lore;
        stack.editMeta(meta -> {
            // One per slot, so using one ration never changes a whole stack.
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(RATION_CHARGES, PersistentDataType.INTEGER, charges);
            meta.lore(lines(lore, Placeholder.unparsed("charges", String.valueOf(charges))));
        });
    }

    // ---- Soulbound ----

    public static boolean isSoulbound(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Byte flag = stack.getPersistentDataContainer().get(SOULBOUND, PersistentDataType.BYTE);
        return flag != null && flag == 1;
    }

    public void markSoulbound(@NotNull ItemStack stack) {
        Component line = line(config.get().itemOptions.soulboundLore, TagResolver.empty());
        stack.editMeta(meta -> {
            meta.getPersistentDataContainer().set(SOULBOUND, PersistentDataType.BYTE, (byte) 1);
            List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(line);
            meta.lore(lore);
        });
    }

    /** Removes the tag and the lore line. Lines are compared as plain text, since saved lore can be restyled. */
    public void clearSoulbound(@NotNull ItemStack stack) {
        String plainLine = PLAIN.serialize(line(config.get().itemOptions.soulboundLore, TagResolver.empty()));
        stack.editMeta(meta -> {
            meta.getPersistentDataContainer().remove(SOULBOUND);
            List<Component> lore = meta.lore();
            if (lore == null) return;
            List<Component> kept = new ArrayList<>(lore);
            kept.removeIf(component -> PLAIN.serialize(component).equals(plainLine));
            meta.lore(kept.isEmpty() ? null : kept);
        });
    }

    // ---- Giving ----

    /** Gives copies on the player's own thread, in full stacks. What doesn't fit drops at their feet. */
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

    /** Item text isn't italic unless the config says so. */
    private static @NotNull Component line(@NotNull String miniMessage, @NotNull TagResolver resolver) {
        return MessageService.parse(miniMessage, resolver).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private static @NotNull List<Component> lines(@NotNull List<String> raw, @NotNull TagResolver resolver) {
        List<Component> out = new ArrayList<>(raw.size());
        for (String text : raw) out.add(line(text, resolver));
        return out;
    }

    private static @NotNull String today(@NotNull String pattern) {
        try {
            return LocalDate.now().format(DateTimeFormatter.ofPattern(pattern));
        } catch (IllegalArgumentException ex) {
            return LocalDate.now().toString();
        }
    }
}
