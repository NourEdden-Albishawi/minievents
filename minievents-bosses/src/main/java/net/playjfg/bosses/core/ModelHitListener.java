package net.playjfg.bosses.core;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Melee against 3D bosses and minions. A player who sees the model doesn't have the real mob in their game, so
 * their click is just a swing in the air. The game reports every swing, so the server looks along the player's
 * eyes itself and hits the mob for them. From there on it's a normal hit: cooldown, crits, enchantments, sweeping.
 */
public final class ModelHitListener implements Listener {

    /** The model glides a moment behind the mob, so allow a little more than its exact box. */
    private static final double AIM_HELP = 0.3;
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
        BossFight fight = registry.activeFight();
        if (fight == null) return;

        int now = player.getTicksLived();
        Integer before = lastSwing.put(player.getUniqueId(), now);
        if (before != null && now >= before && now - before < SWING_PAUSE_TICKS) return;
        // It was a click on something this player does see: a slave, a block, another player...
        Integer other = lastOther.get(player.getUniqueId());
        if (other != null && other == now) return;
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) return;
        // Spears don't click on things. The server already finds what they hit.
        if (player.getInventory().getItemInMainHand().hasData(DataComponentTypes.PIERCING_WEAPON)) return;

        AttributeInstance range = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        Mob target = aimedAt(player, fight, (range == null ? 3 : range.getValue()) + AIM_HELP);
        if (target != null) player.attack(target);
    }

    private static @Nullable Mob aimedAt(@NotNull Player player, @NotNull BossFight fight, double reach) {
        Location eye = player.getEyeLocation();
        Vector from = eye.toVector(), direction = eye.getDirection();

        Mob closest = null;
        double distance = reach;
        for (Mob mob : fight.modelMobs()) {
            if (!Bukkit.isOwnedByCurrentRegion(mob) || !mob.isValid() || !mob.getWorld().equals(eye.getWorld()) || player.canSee(mob)) continue;
            BoundingBox box = mob.getBoundingBox().expand(AIM_HELP);
            double away;
            if (box.contains(from)) {
                away = 0;
            } else {
                RayTraceResult hit = box.rayTrace(from, direction, reach);
                if (hit == null) continue;
                away = hit.getHitPosition().distance(from);
            }
            if (closest == null || away < distance) {
                closest = mob;
                distance = away;
            }
        }
        if (closest == null || distance <= 0) return closest;
        // Not through walls.
        return eye.getWorld().rayTraceBlocks(eye, direction, distance, FluidCollisionMode.NEVER, true) == null ? closest : null;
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
        lastOther.put(player.getUniqueId(), player.getTicksLived());
    }
}
