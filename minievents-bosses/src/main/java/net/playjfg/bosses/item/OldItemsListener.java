package net.playjfg.bosses.item;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;

/** Updates boss items from an older version of the plugin when a player joins with them or takes them out of a chest. */
public final class OldItemsListener implements Listener {

    private final BossItems items;

    public OldItemsListener(@NotNull BossItems items) {
        this.items = items;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onClose(@NotNull InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) refresh(player);
    }

    private void refresh(@NotNull Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack != null && items.refresh(stack)) inventory.setItem(slot, stack);
        }
    }
}
