package net.playjfg.bosses.item;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Beast Whistle: calls a tiny ravager that follows its owner and does nothing else. It hides whenever a real ravager
 * nearby would matter: in fights (so it can't block a hit), near villagers, and when someone goes to bed.
 *
 * Each pet is steered from its owner's thread. If the two end up on different threads, for example after a
 * teleport, the pet is removed and a new one appears next to the owner.
 */
public final class BeastWhistleListener implements Listener {

    /** Marks a pet. */
    private static final NamespacedKey PET_TAG = new NamespacedKey("bosses", "beast_pet");

    private static final int CHECK_TICKS = 10;
    /** Wait before a pet that went missing comes back. */
    private static final long RETURN_MILLIS = 2000;
    private static final long USE_COOLDOWN_MILLIS = 1000;
    /** Farther away than this it's brought back instead of walking. */
    private static final double MAX_DISTANCE = 20;
    /** Villagers run from a ravager within 12 blocks. */
    private static final double VILLAGER_RANGE = 16;
    /** Monsters this close keep players from sleeping. */
    private static final double BED_RANGE = 10;

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final Map<UUID, Pet> pets = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    public BeastWhistleListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    /** One player's called pet. The entity comes and goes; this stays until the pet is sent away. */
    private static final class Pet {
        private volatile @Nullable Ravager entity;
        private volatile @Nullable ScheduledTask task;
        private volatile long hiddenUntil;
    }

    // ---- Calling ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(@NotNull PlayerInteractEvent event) {
        Action action = event.getAction();
        EquipmentSlot hand = event.getHand();
        if (hand == null || action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        Block clicked = event.getClickedBlock();
        if (clicked != null && Tag.BEDS.isTagged(clicked.getType())) {
            makeRoomToSleep(clicked.getLocation());
            return;
        }
        if (!BossItems.is(player.getInventory().getItem(hand), BossItemType.BEAST_WHISTLE)) return;
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < USE_COOLDOWN_MILLIS) return; // both hands, double clicks
        lastUse.put(player.getUniqueId(), now);

        BossesConfig.Whistle settings = config.get().beastmaster.items.whistle;
        if (pets.containsKey(player.getUniqueId())) {
            dismiss(player.getUniqueId());
            MessageService.send(player, settings.dismissedMessage);
            return;
        }
        Pet pet = new Pet();
        pets.put(player.getUniqueId(), pet);
        pet.task = player.getScheduler().runAtFixedRate(plugin, t -> follow(player, pet), () -> dismiss(player.getUniqueId()), 1, CHECK_TICKS);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_2, 0.4f, 1.9f);
        MessageService.send(player, settings.calledMessage);
    }

    private void dismiss(@NotNull UUID owner) {
        Pet pet = pets.remove(owner);
        if (pet == null) return;
        ScheduledTask task = pet.task;
        if (task != null) task.cancel();
        hide(pet);
    }

    /** Takes the entity away. It comes back on its own while the pet is still called. */
    private void hide(@NotNull Pet pet) {
        Ravager entity = pet.entity;
        pet.entity = null;
        pet.hiddenUntil = Math.max(pet.hiddenUntil, System.currentTimeMillis() + RETURN_MILLIS);
        if (entity == null) return;
        if (Bukkit.isOwnedByCurrentRegion(entity)) entity.remove();
        else if (plugin.isEnabled()) entity.getScheduler().run(plugin, t -> entity.remove(), null);
    }

    /** When the plugin stops. */
    public void removeAll() {
        for (UUID owner : pets.keySet()) dismiss(owner);
    }

    // ---- Following (owner's thread) ----

    private void follow(@NotNull Player owner, @NotNull Pet pet) {
        if (pets.get(owner.getUniqueId()) != pet) { // sent away while this was starting
            ScheduledTask task = pet.task;
            if (task != null) task.cancel();
            hide(pet);
            return;
        }
        if (!hasWhistle(owner)) {
            dismiss(owner.getUniqueId());
            return;
        }
        BossesConfig.Whistle settings = config.get().beastmaster.items.whistle;
        Location at = owner.getLocation();
        Ravager entity = pet.entity;
        boolean gone = entity != null && (!Bukkit.isOwnedByCurrentRegion(entity) || !entity.isValid()
                || !entity.getWorld().equals(at.getWorld()) || entity.getLocation().distanceSquared(at) > MAX_DISTANCE * MAX_DISTANCE);
        if (gone || entity != null && !mayShow(owner, pet, settings)) {
            hide(pet);
            return;
        }
        if (entity == null) {
            if (((Entity) owner).isOnGround() && mayShow(owner, pet, settings)) {
                pet.entity = spawn(owner, settings);
                if (pet.entity == null) pet.hiddenUntil = System.currentTimeMillis() + RETURN_MILLIS; // try again later
            }
            return;
        }
        double distance = entity.getLocation().distance(at);
        if (distance > Math.max(1.5, settings.followDistance)) entity.getPathfinder().moveTo(owner, 1.2);
        else entity.getPathfinder().stopPathfinding();
        entity.lookAt(owner);
    }

    private static boolean mayShow(@NotNull Player owner, @NotNull Pet pet, @NotNull BossesConfig.Whistle settings) {
        return System.currentTimeMillis() >= pet.hiddenUntil
                && !owner.isDead() && !owner.isSleeping() && !owner.isInvisible()
                && owner.getGameMode() != GameMode.SPECTATOR
                && owner.getWorld().getDifficulty() != Difficulty.PEACEFUL // it would vanish at once
                && (!settings.hideNearVillagers
                    || owner.getLocation().getNearbyEntitiesByType(Villager.class, VILLAGER_RANGE).isEmpty());
    }

    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists on 26.3+ servers
    private @Nullable Ravager spawn(@NotNull Player owner, @NotNull BossesConfig.Whistle settings) {
        Location at = owner.getLocation();
        Vector behind = at.getDirection().setY(0);
        behind = behind.lengthSquared() < 0.01 ? new Vector() : behind.normalize().multiply(-1.5);
        Location spot = Fx.ground(at.clone().add(behind), 1, 2);
        if (spot == null) spot = at;
        Ravager entity = spot.getWorld().spawn(spot, Ravager.class, CreatureSpawnEvent.SpawnReason.CUSTOM, pet -> {
            pet.getPersistentDataContainer().set(PET_TAG, PersistentDataType.BYTE, (byte) 1);
            pet.setPersistent(false);
            pet.setRemoveWhenFarAway(false);
            pet.setInvulnerable(true);
            pet.setCollidable(false);
            pet.setSilent(true);
            pet.setCanPickupItems(false);
            pet.setCanJoinRaid(false);
            BossFight.setAttribute(pet, Attribute.SCALE, Math.clamp(settings.scale, 0.1, 1));
            BossFight.setAttribute(pet, Attribute.STEP_HEIGHT, 1.1);
            if (!settings.petName.isBlank()) {
                pet.customName(MessageService.parse(settings.petName, Placeholder.unparsed("player", owner.getName())));
            }
        });
        if (!entity.isValid()) return null; // another plugin doesn't allow it here
        Bukkit.getMobGoals().removeAllGoals(entity); // no hunting, only following
        spot.getWorld().spawnParticle(Particle.CLOUD, spot.clone().add(0, 0.3, 0), 6, 0.2, 0.2, 0.2, 0.01);
        return entity;
    }

    private static boolean hasWhistle(@NotNull Player player) {
        for (var item : player.getInventory().getContents()) {
            if (BossItems.is(item, BossItemType.BEAST_WHISTLE)) return true;
        }
        return BossItems.is(player.getItemOnCursor(), BossItemType.BEAST_WHISTLE); // being moved around
    }

    // ---- Hiding ----

    /** Any fight its owner is in, on either side. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFight(@NotNull EntityDamageByEntityEvent event) {
        if (pets.isEmpty()) return;
        inFight(event.getEntity());
        Entity damager = event.getDamager();
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) damager = shooter;
        inFight(damager);
    }

    /** Only sets the time, because this may not be the owner's thread. Their next check hides the pet. */
    private void inFight(@NotNull Entity entity) {
        Pet pet = pets.get(entity.getUniqueId());
        if (pet == null) return;
        long seconds = Math.max(0, config.get().beastmaster.items.whistle.hideInFightSeconds);
        pet.hiddenUntil = Math.max(pet.hiddenUntil, System.currentTimeMillis() + seconds * 1000);
    }

    private void makeRoomToSleep(@NotNull Location bed) {
        for (Pet pet : pets.values()) {
            Ravager entity = pet.entity;
            if (entity == null || !Bukkit.isOwnedByCurrentRegion(entity) || !entity.getWorld().equals(bed.getWorld())) continue;
            if (entity.getLocation().distanceSquared(bed) <= BED_RANGE * BED_RANGE) hide(pet);
        }
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        dismiss(event.getPlayer().getUniqueId());
        lastUse.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOwnerDeath(@NotNull PlayerDeathEvent event) {
        dismiss(event.getPlayer().getUniqueId());
    }

    // ---- Keeping it harmless ----

    /** Iron golems and wolves leave it alone, and it never targets anything. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(@NotNull EntityTargetEvent event) {
        Entity target = event.getTarget();
        if (isPet(event.getEntity()) || target != null && Bukkit.isOwnedByCurrentRegion(target) && isPet(target)) event.setCancelled(true);
    }

    /** Ravagers break leaves and crops they walk into. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakBlock(@NotNull EntityChangeBlockEvent event) {
        if (isPet(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMount(@NotNull EntityMountEvent event) {
        if (isPet(event.getEntity()) || isPet(event.getMount())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeash(@NotNull PlayerLeashEntityEvent event) {
        if (isPet(event.getEntity())) event.setCancelled(true);
    }

    /** Right-click to pet it. Also keeps name tags off it. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPat(@NotNull PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (!isPet(entity)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Location above = entity.getLocation().add(0, entity.getHeight() + 0.2, 0);
        entity.getWorld().spawnParticle(Particle.HEART, above, 2, 0.2, 0.1, 0.2, 0);
        entity.getWorld().playSound(above, Sound.ENTITY_RAVAGER_CELEBRATE, 0.4f, 2f);
    }

    private static boolean isPet(@NotNull Entity entity) {
        return entity instanceof Ravager && entity.getPersistentDataContainer().has(PET_TAG);
    }
}
