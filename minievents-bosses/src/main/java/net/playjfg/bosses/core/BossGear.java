package net.playjfg.bosses.core;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAttributeModifiers;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/** Items bosses hold for looks. */
public final class BossGear {

    private BossGear() {}

    /** The item without its own attack damage, so the configured damage is the only number that counts. */
    public static @NotNull ItemStack weapon(@NotNull String name) {
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) return ItemStack.empty();
        ItemStack item = ItemStack.of(material);
        item.setData(DataComponentTypes.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.itemAttributes().build());
        item.unsetData(DataComponentTypes.WEAPON); // an axe would knock shields out of use
        return item;
    }
}
