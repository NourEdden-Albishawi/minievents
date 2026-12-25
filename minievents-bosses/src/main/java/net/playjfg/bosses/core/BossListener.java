package net.playjfg.bosses.core;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Entity events for every boss: routes damage to the running fight, keeps bosses and minions fireproof,
 * keeps health name tags current, and replaces vanilla drops and death messages.
 */
public final class BossListener implements Listener {

    private final Plugin plugin;
    private final BossRegistry registry;

    public BossListener(@NotNull Plugin plugin, @NotNull BossRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity entity = event.getEntity();
        BossFight fight = registry.fightOf(entity);
        if (fight != null) {
            fight.handleDamage(event);
            return;
        }
        if (!(entity instanceof LivingEntity living) || entity instanceof Player || entity.getPersistentDataContainer().isEmpty()) return;

        if (has(entity, BossFight.OBJECT_TAG)) {
            // Breakable objects only take damage from players.
            Player attacker = event instanceof EntityDamageByEntityEvent byEntity ? playerBehind(byEntity.getDamager()) : null;
            BossFight owner = fightBehind(entity);
            if (attacker == null || owner != null && !owner.canBreakObjects(attacker)) {
                event.setCancelled(true);
                return;
            }
            refreshNameLater(living);
            return;
        }
        if (!has(entity, BossFight.MINION_TAG)) return;

        switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> {
                event.setCancelled(true);
                entity.setFireTicks(0);
                return;
            }
            default -> { }
        }
        refreshNameLater(living);
        BossFight owner = fightBehind(entity);
        if (owner != null) owner.showMinionHurt(living);
    }

    /**
     * Vanilla logs "Named entity ... died" for every mob with a name, before any death event.
     * Clearing the name on the killing hit keeps the console clean (and no one sees it: the mob is dying).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLethalHit(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity living) || living instanceof Player || !isBossEntity(living)) return;
        if (event.getFinalDamage() < living.getHealth()) return;
        living.customName(null);
        living.setCustomNameVisible(false);
    }

    /** A trapped player can't be hit by the boss or its minions. Also drops built-in hits of a boss that times its own. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHitCaged(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isBossEntity(event.getDamager())) return;
        BossFight fight = fightBehind(event.getDamager());
        if (fight == null) return;
        if (fight.shields(player) || has(event.getDamager(), BossFight.BOSS_TAG) && fight.ignoresHit()) event.setCancelled(true);
    }

    /** Tells the fight when its boss really hurt a player (not blocked by a shield or another plugin). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getFinalDamage() <= 0) return;
        Entity damager = event.getDamager();
        BossFight fight = registry.fightOf(damager);
        if (fight != null) {
            fight.handleHit(player, damager);
        } else if (has(damager, BossFight.MINION_TAG)) {
            fight = fightBehind(damager);
            if (fight != null) {
                fight.showMinionAttack(damager);
                fight.handleMinionHit(player);
            }
        }
    }

    /** No trapping bosses or minions in boats and minecarts. A boss may only ride its own mount. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        if (!(event.getEntity() instanceof LivingEntity) || !isBossEntity(event.getEntity())) return;
        BossFight fight = registry.fightOf(event.getEntity());
        if (fight == null || !fight.isPair(event.getEntity(), event.getMount())) event.setCancelled(true);
    }

    /** Keeps a boss on its mount, for example when the mount goes under water. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        BossFight fight = registry.fightOf(event.getEntity());
        if (fight != null && event.isCancellable() && fight.staysMounted(event.getEntity(), event.getDismounted())) event.setCancelled(true);
    }

    /** War wolves can't be made anyone's pet. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTame(EntityTameEvent event) {
        if (isBossEntity(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeash(PlayerLeashEntityEvent event) {
        if (isBossEntity(event.getEntity())) event.setCancelled(true);
    }

    /** Ravagers tear through leaves and crops. A boss leaves the arena as it is. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakBlock(EntityChangeBlockEvent event) {
        if (isBossEntity(event.getEntity())) event.setCancelled(true);
    }

    /** Swaps the death message for a boss one when the boss, a minion or an ability got the kill. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!(player.getLastDamageCause() instanceof EntityDamageByEntityEvent last)) return;
        Entity killer = last.getDamager();
        if (killer instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) killer = shooter;
        BossModule module = registry.moduleOf(killer);
        if (module == null) return;

        String cause = "melee";
        if (has(killer, BossFight.BOSS_TAG)) {
            BossFight fight = module.fightOf(killer);
            if (fight != null) {
                cause = fight.recentHitCause(player.getUniqueId());
                if (cause.equals("melee")) cause = fight.meleeCause(killer);
            }
        } else if (has(killer, BossFight.MINION_TAG)) {
            cause = module.minionDeathKey();
        }
        BossSettings settings = module.settings();
        Map<String, String> messages = settings.messages().deathMessages;
        String template = messages.getOrDefault(cause, messages.get("melee"));
        if (template == null || template.isBlank()) return;
        event.deathMessage(MessageService.parse(template,
                Placeholder.unparsed("player", player.getName()),
                Placeholder.parsed("boss", settings.boss().name)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        // Almost always a player.
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof Player) && has(living, BossFight.MINION_TAG)) refreshNameLater(living);
    }

    /** Covers lava, fire blocks, sunlight, Fire Aspect and Flame arrows: no flames on bosses or minions at all. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (!isBossEntity(event.getEntity())) return;
        event.setCancelled(true);
        event.getEntity().setFireTicks(0);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!isBossEntity(entity)) return;
        event.getDrops().clear();
        event.setDroppedExp(0);

        if (!has(entity, BossFight.MINION_TAG)) return;
        BossModule module = registry.moduleOf(entity);
        if (module == null) return;
        BossFight owner = module.activeFight();
        if (owner != null) owner.showMinionDeath(entity);
        // Minions drop crafting items, but only to players.
        if (entity.getKiller() != null) event.getDrops().addAll(module.minionDrops());
    }

    private @Nullable BossFight fightBehind(@NotNull Entity entity) {
        BossModule module = registry.moduleOf(entity);
        return module == null ? null : module.activeFight();
    }

    /**
     * Right-clicks on things the fight spawned, like braziers. Also runs when another plugin cancelled the
     * event, because arenas are often inside protected regions.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (event.getHand() != EquipmentSlot.HAND || !(entity instanceof Interaction) || !isBossEntity(entity)) return;
        event.setCancelled(true);
        BossFight fight = fightBehind(entity);
        if (fight != null) fight.handleInteract(event.getPlayer(), entity);
    }

    /** The health in the damage event isn't applied yet, so update the name one tick later. */
    private void refreshNameLater(@NotNull LivingEntity entity) {
        entity.getScheduler().run(plugin, t -> {
            if (entity.isValid() && !entity.isDead()) BossFight.refreshHealthName(entity);
        }, null);
    }

    /** These run for every mob on the server, and almost none of them has any tags at all. */
    private static boolean isBossEntity(@NotNull Entity entity) {
        PersistentDataContainer tags = entity.getPersistentDataContainer();
        return !tags.isEmpty() && (tags.has(BossFight.BOSS_TAG) || tags.has(BossFight.SPAWNED_TAG));
    }

    private static boolean has(@NotNull Entity entity, @NotNull NamespacedKey tag) {
        PersistentDataContainer tags = entity.getPersistentDataContainer();
        return !tags.isEmpty() && tags.has(tag);
    }

    private static @Nullable Player playerBehind(@NotNull Entity damager) {
        if (damager instanceof Player player) return player;
        return damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter ? shooter : null;
    }
}
