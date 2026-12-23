package net.playjfg.bosses.item;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.titan.TitanModule;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Titanium Plating: drop it onto a chestplate in your inventory to plate it. A plated chestplate takes
 * less damage from mobs and reflects some back to them. It never does anything when a player is the
 * attacker, so PvP on the SMP stays untouched.
 */
public final class BossItemListener implements Listener {

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossItems items;
    private final TitanModule module;

    public BossItemListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossItems items,
                            @NotNull TitanModule module) {
        this.plugin = plugin;
        this.config = config;
        this.items = items;
        this.module = module;
    }

    // ---- Applying ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onApply(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
        if (!(event.getClickedInventory() instanceof PlayerInventory)) return;

        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();
        if (!BossItems.is(cursor, BossItemType.TITANIUM_PLATING)) return;
        if (target == null || target.isEmpty() || !isChestplate(target)) return;

        event.setCancelled(true);
        BossesConfig.Plating plating = config.get().titan.items.plating;
        if (BossItems.isPlated(target)) {
            MessageService.send(player, plating.alreadyMessage);
            return;
        }

        items.applyPlating(target);
        event.setCurrentItem(target);
        cursor.setAmount(cursor.getAmount() - 1);
        event.getView().setCursor(cursor.getAmount() > 0 ? cursor : null);
        player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 1f, 0.8f);
        MessageService.send(player, plating.appliedMessage);
    }

    private static boolean isChestplate(@NotNull ItemStack stack) {
        return stack.getType().name().endsWith("_CHESTPLATE") && stack.getAmount() == 1;
    }

    /** None of the boss items are meant to be blocks (placing one would also wipe its tags). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(@NotNull BlockPlaceEvent event) {
        if (BossItems.typeOf(event.getItemInHand()) == null) return;
        event.setCancelled(true);
        MessageService.send(event.getPlayer(), config.get().titan.messages.cannotPlace);
    }

    // ---- Titan Summoning Core ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onUseCore(@NotNull PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot hand = event.getHand();
        if (hand == null) return;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItem(hand);
        if (!BossItems.is(held, BossItemType.TITAN_SUMMONING_CORE)) return;
        event.setCancelled(true);

        BossesConfig.Titan titan = config.get().titan;
        BossesConfig.Summoning summoning = titan.items.summoning;
        String distance = String.valueOf((int) summoning.maxDistance);
        String spawn = nearestSpawn(titan, player.getLocation(), summoning.maxDistance);
        if (spawn == null) {
            MessageService.send(player, summoning.tooFar, Placeholder.unparsed("distance", distance));
            return;
        }
        switch (module.startNow(spawn)) {
            case STARTED -> {
                held.setAmount(held.getAmount() - 1);
                player.getInventory().setItem(hand, held.getAmount() > 0 ? held : null);
                MessageService.broadcast(summoning.summoned, TagResolver.resolver(
                        Placeholder.unparsed("player", player.getName()),
                        Placeholder.unparsed("spawn", spawn)));
            }
            case ALREADY_RUNNING -> MessageService.send(player, summoning.alreadyRunning);
            default -> MessageService.send(player, summoning.unavailable);
        }
    }

    private static @Nullable String nearestSpawn(@NotNull BossesConfig.Titan titan, @NotNull Location at, double maxDistance) {
        String best = null;
        double bestDistance = maxDistance * maxDistance;
        for (Map.Entry<String, BossesConfig.SpawnPoint> entry : titan.spawns.entrySet()) {
            BossesConfig.SpawnPoint point = entry.getValue();
            if (!at.getWorld().getName().equals(point.world)) continue;
            double dx = at.getX() - point.x, dy = at.getY() - point.y, dz = at.getZ() - point.z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = entry.getKey();
            }
        }
        return best;
    }

    // ---- The effect (PvE only) ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHurt(@NotNull EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!BossItems.isPlated(victim.getInventory().getChestplate())) return;

        LivingEntity attacker = attacker(event.getDamager());
        if (attacker == null || attacker instanceof Player) return; // never in PvP

        BossesConfig.Plating plating = config.get().titan.items.plating;
        double reduction = Math.clamp(plating.damageReductionPercent, 0.0, 100.0) / 100.0;
        event.setDamage(event.getDamage() * (1 - reduction));

        double reflected = event.getFinalDamage() * Math.max(0, plating.reflectPercent) / 100.0;
        if (reflected > 0) {
            // The attacker may be on another region's thread (an arrow from far away).
            attacker.getScheduler().run(plugin, t -> {
                if (attacker.isValid() && !attacker.isDead()) attacker.damage(reflected, victim);
            }, null);
        }
    }

    private static @Nullable LivingEntity attacker(@NotNull Entity damager) {
        if (damager instanceof LivingEntity living) return living;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter) return shooter;
        return null;
    }
}
