package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.message.MessageService;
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
import java.util.function.Supplier;

/**
 * Builds the Titan Anchor and recognises it. Other JFG plugins (like the power tools) only need
 * the shared jfg:item_id key with the value "titan_anchor".
 */
public final class TitanAnchorItem {

    /** Same key the KoTH items use, so JFGTools can read every custom item the same way. */
    public static final NamespacedKey ITEM_ID = new NamespacedKey("jfg", "item_id");
    public static final String ID = "titan_anchor";

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;

    public TitanAnchorItem(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    public @NotNull ItemStack create() {
        BossesConfig.ItemSettings settings = config.get().titan.titanAnchor;
        Material material = Material.matchMaterial(settings.material);
        if (material == null || !material.isItem() || material.isAir()) material = Material.BEACON;

        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(line(settings.displayName));
            List<Component> lore = new ArrayList<>(settings.lore.size());
            for (String text : settings.lore) lore.add(line(text));
            meta.lore(lore);
            if (settings.glow) meta.setEnchantmentGlintOverride(true);
            NamespacedKey model = settings.itemModel == null || settings.itemModel.isBlank()
                    ? null
                    : NamespacedKey.fromString(settings.itemModel.trim());
            if (model != null) meta.setItemModel(model);
            meta.getPersistentDataContainer().set(ITEM_ID, PersistentDataType.STRING, ID);
        });
        return stack;
    }

    public static boolean is(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return ID.equals(stack.getPersistentDataContainer().get(ITEM_ID, PersistentDataType.STRING));
    }

    /** Gives copies on the player's own thread. What doesn't fit drops at their feet. */
    public void give(@NotNull Player player, int amount) {
        ItemStack item = create();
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

    private static @NotNull Component line(@NotNull String miniMessage) {
        return MessageService.parse(miniMessage).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
