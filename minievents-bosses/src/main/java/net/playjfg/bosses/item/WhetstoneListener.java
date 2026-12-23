package net.playjfg.bosses.item;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Reaver's Whetstone: drop it onto a sword or axe in your inventory to sharpen it. A sharpened weapon does more
 * damage to boss minions only. Never to players or to the bosses, so PvP and the leaderboard stay untouched.
 */
public final class WhetstoneListener implements Listener {

    private final Supplier<BossesConfig> config;
    private final BossItems items;

    public WhetstoneListener(@NotNull Supplier<BossesConfig> config, @NotNull BossItems items) {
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
        if (!BossItems.is(cursor, BossItemType.REAVERS_WHETSTONE)) return;
        if (target == null || target.isEmpty() || target.getAmount() != 1 || !isWeapon(target.getType())) return;

        event.setCancelled(true);
        BossesConfig.Whetstone whetstone = config.get().bloodReaver.items.whetstone;
        if (BossItems.isSharpened(target)) {
            MessageService.send(player, whetstone.alreadyMessage);
            return;
        }
        items.sharpen(target);
        event.setCurrentItem(target);
        cursor.setAmount(cursor.getAmount() - 1);
        event.getView().setCursor(cursor.getAmount() > 0 ? cursor : null);
        player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1f, 0.8f);
        MessageService.send(player, whetstone.appliedMessage);
    }

    /** Swords and axes, not pickaxes. */
    public static boolean isWeapon(@NotNull Material type) {
        return type.name().endsWith("_SWORD") || type.name().endsWith("_AXE");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(@NotNull EntityDamageByEntityEvent event) {
        // Only real swings: not arrows or thorns while holding the weapon.
        if (event.getCause() != DamageCause.ENTITY_ATTACK && event.getCause() != DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (!(event.getDamager() instanceof Player player) || event.getEntity() instanceof Player) return;
        if (!event.getEntity().getPersistentDataContainer().has(BossFight.MINION_TAG)) return;
        if (!BossItems.isSharpened(player.getInventory().getItemInMainHand())) return;
        event.setDamage(event.getDamage() * (1 + Math.max(0, config.get().bloodReaver.items.whetstone.bonusPercent) / 100));
    }
}
