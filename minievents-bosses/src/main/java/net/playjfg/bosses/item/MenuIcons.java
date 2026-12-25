package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.Menus;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Builds what a menu shows from its settings in config.yml. */
final class MenuIcons {

    private MenuIcons() {
    }

    static @NotNull ItemStack icon(@NotNull Menus.Icon icon, @NotNull TagResolver tags) {
        ItemStack stack = new ItemStack(material(icon.icon));
        stack.editMeta(meta -> {
            meta.displayName(BossItems.line(icon.name, tags));
            meta.lore(lines(icon.lore, tags));
            if (icon.glow) meta.setEnchantmentGlintOverride(true);
            NamespacedKey model = icon.itemModel.isBlank() ? null : NamespacedKey.fromString(icon.itemModel.trim());
            if (model != null) meta.setItemModel(model);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES); // a button isn't a weapon
        });
        return stack;
    }

    static @NotNull List<Component> lines(@NotNull List<String> lore, @NotNull TagResolver tags) {
        return lore.stream().map(line -> BossItems.line(line, tags)).toList();
    }

    /** Puts something in every slot, before the buttons go on top. */
    static void fill(@NotNull Inventory menu, @Nullable String filler) {
        if (filler == null || filler.isBlank()) return;
        ItemStack stack = new ItemStack(material(filler));
        stack.editMeta(meta -> meta.setHideTooltip(true));
        for (int slot = 0; slot < menu.getSize(); slot++) menu.setItem(slot, stack);
    }

    static void put(@NotNull Inventory menu, int slot, @NotNull ItemStack stack) {
        if (slot >= 0 && slot < menu.getSize()) menu.setItem(slot, stack);
    }

    private static @NotNull Material material(@NotNull String name) {
        Material material = Material.matchMaterial(name);
        return material == null || !material.isItem() || material.isAir() ? Material.STONE : material;
    }
}
