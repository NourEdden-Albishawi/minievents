package net.playjfg.koth.item;

import net.playjfg.koth.config.KothConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.jetbrains.annotations.NotNull;

import java.util.Iterator;
import java.util.function.Supplier;

/**
 * Items you drop onto other items in your inventory (Repair Rune, Soulbound Sigil),
 * and the one-time save a Soulbound Sigil gives on death.
 */
public final class KothItemApplyListener implements Listener {

    private final Supplier<KothConfig> config;
    private final KothItems items;

    public KothItemApplyListener(@NotNull Supplier<KothConfig> config, @NotNull KothItems items) {
        this.config = config;
        this.items = items;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onApply(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
        if (!(event.getClickedInventory() instanceof PlayerInventory)) return;

        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();
        KothItemType type = KothItems.typeOf(cursor);
        if (type != KothItemType.REPAIR_RUNE && type != KothItemType.SOULBOUND_SIGIL) return;
        // Never onto KoTH items, so runes and sigils still stack normally.
        if (target == null || target.isEmpty() || KothItems.typeOf(target) != null) return;

        boolean applied = type == KothItemType.REPAIR_RUNE
                ? repair(player, event, target)
                : bind(player, event, target);
        if (!applied) return;

        cursor.setAmount(cursor.getAmount() - 1);
        event.getView().setCursor(cursor.getAmount() > 0 ? cursor : null);
        event.setCurrentItem(target);
    }

    /** Restores half the max durability. Items without durability swap places as normal. */
    private boolean repair(@NotNull Player player, @NotNull InventoryClickEvent event, @NotNull ItemStack target) {
        if (!(target.getItemMeta() instanceof Damageable damageable)) return false;
        int max = damageable.hasMaxDamage() ? damageable.getMaxDamage() : target.getType().getMaxDurability();
        if (max <= 0) return false;

        event.setCancelled(true);
        if (damageable.getDamage() <= 0) {
            MessageService.send(player, config.get().itemMessages.runeFull);
            return false;
        }
        target.editMeta(Damageable.class, meta -> meta.setDamage(Math.max(0, meta.getDamage() - max / 2)));
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 1f);
        MessageService.send(player, config.get().itemMessages.runeApplied);
        return true;
    }

    /** Only single, damageable gear (tools, weapons, armor) can be bound. */
    private boolean bind(@NotNull Player player, @NotNull InventoryClickEvent event, @NotNull ItemStack target) {
        if (target.getMaxStackSize() > 1) return false;
        if (!(target.getItemMeta() instanceof Damageable damageable)) return false;
        int max = damageable.hasMaxDamage() ? damageable.getMaxDamage() : target.getType().getMaxDurability();
        if (max <= 0) return false;

        event.setCancelled(true);
        if (KothItems.isSoulbound(target)) {
            MessageService.send(player, config.get().itemMessages.sigilAlready);
            return false;
        }
        items.markSoulbound(target);
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.8f);
        MessageService.send(player, config.get().itemMessages.sigilApplied);
        return true;
    }

    /** Soulbound items stay with the player once; the sigil is used up. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(@NotNull PlayerDeathEvent event) {
        if (event.getKeepInventory()) return;

        boolean saved = false;
        Iterator<ItemStack> drops = event.getDrops().iterator();
        while (drops.hasNext()) {
            ItemStack drop = drops.next();
            if (!KothItems.isSoulbound(drop)) continue;
            drops.remove();
            ItemStack kept = drop.clone();
            items.clearSoulbound(kept);
            event.getItemsToKeep().add(kept);
            saved = true;
        }
        if (saved) MessageService.send(event.getPlayer(), config.get().itemMessages.soulboundSaved);
    }
}
