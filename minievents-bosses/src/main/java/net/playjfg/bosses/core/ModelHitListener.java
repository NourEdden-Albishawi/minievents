package net.playjfg.bosses.core;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hits on parts of a boss or minion that the player's own game doesn't know about, see {@link Hitboxes}. With the 3D
 * models that's all of it: the real mob isn't there for these players, so their click is just a swing in the air.
 * The game reports every swing, so the server looks along the player's eyes itself and hits the mob for them.
 * From there on it's a normal hit: cooldown, crits, enchantments, sweeping.
 */
public final class ModelHitListener implements Listener {

    /** A little more than what the game itself allows, because the model is never exactly where the server thinks. */
    private static final double MORE_REACH = 0.3;
    /** Digging swings all the time. Only the first of several quick swings can hit. */
    private static final int SWING_PAUSE_TICKS = 4;

    private final BossRegistry registry;
    /** The player's own tick of their last swing, and of their last click that did something else. */
    private final Map<UUID, Integer> lastSwing = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastOther = new ConcurrentHashMap<>();

    public ModelHitListener(@NotNull BossRegistry registry) {
        this.registry = registry;
    }

    /** Also runs when another plugin cancelled the swing animation: that doesn't cancel a normal hit either. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        BossFight fight = registry.spawnedFight();
        if (fight == null) return;

        int now = player.getTicksLived();
        Integer before = lastSwing.put(player.getUniqueId(), now);
        if (before != null && now >= before && now - before < SWING_PAUSE_TICKS) return;
        // It was a click on something this player does see: a slave, a block, another player...
        Integer other = lastOther.get(player.getUniqueId());
        if (other != null && (other == now || other == now - 1)) return;
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) return;
        // Spears don't click on things. The server already finds what they hit.
        if (player.getInventory().getItemInMainHand().hasData(DataComponentTypes.PIERCING_WEAPON)) return;

        AttributeInstance range = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        Mob target = fight.hitboxes().aimedAt(player, (range == null ? 3 : range.getValue()) + MORE_REACH);
        if (target != null) player.attack(target);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(ProjectileLaunchEvent event) {
        BossFight fight = registry.spawnedFight();
        if (fight == null || !(event.getEntity() instanceof AbstractArrow arrow) || !(arrow.getShooter() instanceof Player shooter)) return;
        fight.hitboxes().follow(arrow, shooter);
    }

    // ---- Clicks that already did something ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        remember(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction().isRightClick()) remember(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseEntity(PlayerInteractEntityEvent event) {
        remember(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        remember(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastSwing.remove(event.getPlayer().getUniqueId());
        lastOther.remove(event.getPlayer().getUniqueId());
    }

    private void remember(@NotNull Player player) {
        if (registry.spawnedFight() == null) return; // almost always: these run for every click on the server
        lastOther.put(player.getUniqueId(), player.getTicksLived());
    }
}
