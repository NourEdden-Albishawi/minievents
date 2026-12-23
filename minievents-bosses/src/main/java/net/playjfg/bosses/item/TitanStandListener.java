package net.playjfg.bosses.item;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The Titan Reactor (item id titan_stand), a shard generator. A placed stand remembers its owner and how many shards it holds in
 * its own data, so it survives restarts. Each loaded stand runs a timer on its own thread: the stand
 * alone makes a few shards a minute, and every matching Titan armor piece on it adds more.
 * Only the owner (or an admin) can dress, collect from or break it.
 */
public final class TitanStandListener implements Listener {

    private static final NamespacedKey OWNER = new NamespacedKey("bosses", "stand_owner");
    private static final NamespacedKey OWNER_NAME = new NamespacedKey("bosses", "stand_owner_name");
    private static final NamespacedKey STORED = new NamespacedKey("bosses", "stand_stored");
    /** On a stand with a Coolant Cell in it. */
    private static final NamespacedKey COOLED = new NamespacedKey("bosses", "stand_cooled");
    private static final String ADMIN = "bosses.admin";

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossItems items;
    private final TitanStandLook look;
    /** Stands with a running timer, so a stand never gets two. */
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    /** @param usesPack which players see the 3D model */
    public TitanStandListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossItems items,
                              @NotNull Predicate<Player> usesPack) {
        this.look = new TitanStandLook(plugin, usesPack);
        this.plugin = plugin;
        this.config = config;
        this.items = items;
    }

    public static boolean isGenerator(@Nullable Entity entity) {
        return entity instanceof ArmorStand && entity.getPersistentDataContainer().has(OWNER);
    }

    // ---- Placing and loading ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(@NotNull EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand)) return;
        Player player = event.getPlayer();
        if (player == null) return;
        ItemStack held = player.getInventory().getItem(event.getHand());
        if (!BossItems.is(held, BossItemType.TITAN_STAND)) return;

        PersistentDataContainer data = stand.getPersistentDataContainer();
        data.set(OWNER, PersistentDataType.STRING, player.getUniqueId().toString());
        data.set(OWNER_NAME, PersistentDataType.STRING, player.getName());
        data.set(STORED, PersistentDataType.INTEGER, 0);
        stand.setArms(true);
        if (config.get().titan.items.generator.customLook) look.dress(stand);
        MessageService.send(player, config.get().titan.items.generator.placed);

        // The stand joins the world right after this event; start its timer once it has.
        player.getScheduler().runDelayed(plugin, t -> {
            if (stand.isValid()) stand.getScheduler().run(plugin, s -> start(stand), null);
        }, null, 1L);
    }

    /** Covers chunk loads and restarts: every generator stand that appears gets its timer back. */
    @EventHandler
    public void onAdd(@NotNull EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof ArmorStand stand && isGenerator(stand)) start(stand);
    }

    private void start(@NotNull ArmorStand stand) {
        UUID id = stand.getUniqueId();
        if (!stand.isValid() || !running.add(id)) return;
        long period = Math.max(1, config.get().titan.items.generator.intervalSeconds) * 20L;
        // Retired (unloaded or removed): forget it, the next load starts a new timer.
        if (stand.getScheduler().runAtFixedRate(plugin, t -> generate(stand), () -> running.remove(id), period, period) == null) {
            running.remove(id);
            return;
        }
        refreshName(stand);
        stand.getScheduler().runAtFixedRate(plugin, t -> updateLook(stand), null, 1L, TitanStandLook.UPDATE_TICKS);
    }

    private void updateLook(@NotNull ArmorStand stand) {
        if (!stand.isValid()) return;
        BossesConfig.Generator generator = config.get().titan.items.generator;
        // Paid out straight away, it's never full. All lights then just mean that it runs.
        int lights = generator.autoDeposit || generator.maxStored <= 0 ? 4
                : (int) Math.ceil(4.0 * stored(stand) / generator.maxStored);
        look.update(stand, generator.customLook, isCooled(stand), Math.clamp(lights, 0, 4));
    }

    /** Broken or unloaded: its look goes with it. */
    @EventHandler
    public void onRemove(@NotNull EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof ArmorStand stand) look.forget(stand.getUniqueId());
    }

    // ---- Generating ----

    private void generate(@NotNull ArmorStand stand) {
        if (!stand.isValid()) return;
        BossesConfig.Generator generator = config.get().titan.items.generator;
        int amount = (int) Math.round(rate(stand, generator) * Math.max(1, generator.intervalSeconds) / 60.0);
        if (amount <= 0) return;

        Player owner = owner(stand);
        if (generator.autoDeposit && owner != null) {
            pay(owner.getName(), amount);
        } else {
            int stored = stored(stand);
            int max = Math.max(0, generator.maxStored);
            if (stored >= max) return;
            stand.getPersistentDataContainer().set(STORED, PersistentDataType.INTEGER, Math.min(max, stored + amount));
        }
        refreshName(stand);
        stand.getWorld().spawnParticle(Particle.WAX_OFF, stand.getLocation().add(0, 1.2, 0), 6, 0.3, 0.5, 0.3, 0);
    }

    /** Shards per minute: the stand itself plus each Titan piece worn in its own slot, plus the Coolant Cell bonus. */
    private int rate(@NotNull ArmorStand stand, @NotNull BossesConfig.Generator generator) {
        int rate = generator.standRate;
        EntityEquipment equipment = stand.getEquipment();
        if (BossItems.is(equipment.getHelmet(), BossItemType.TITAN_HELMET)) rate += generator.helmetRate;
        if (BossItems.is(equipment.getChestplate(), BossItemType.TITAN_CHESTPLATE)) rate += generator.chestplateRate;
        if (BossItems.is(equipment.getLeggings(), BossItemType.TITAN_LEGGINGS)) rate += generator.leggingsRate;
        if (BossItems.is(equipment.getBoots(), BossItemType.TITAN_BOOTS)) rate += generator.bootsRate;
        if (isCooled(stand)) {
            rate = (int) Math.round(rate * (1 + Math.max(0, config.get().frostWarden.items.coolant.bonusPercent) / 100));
        }
        return Math.max(0, rate);
    }

    private void refreshName(@NotNull ArmorStand stand) {
        BossesConfig.Generator generator = config.get().titan.items.generator;
        String template = generator.nameTag + (isCooled(stand) ? config.get().frostWarden.items.coolant.nameTagSuffix : "");
        stand.customName(MessageService.parse(template, TagResolver.resolver(
                Placeholder.unparsed("owner", ownerName(stand)),
                Placeholder.unparsed("rate", String.valueOf(rate(stand, generator))),
                Placeholder.unparsed("stored", String.valueOf(stored(stand))),
                Placeholder.unparsed("max", String.valueOf(generator.maxStored)))));
        stand.setCustomNameVisible(true);
    }

    private void pay(@NotNull String playerName, int amount) {
        String command = config.get().titan.items.generator.payCommand
                .replace("%player%", playerName)
                .replace("%amount%", String.valueOf(amount));
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
    }

    // ---- Owner actions ----

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(@NotNull PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof ArmorStand stand) || !isGenerator(stand)) return;
        Player player = event.getPlayer();
        BossesConfig.Generator generator = config.get().titan.items.generator;

        if (!canUse(player, stand)) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) {
                MessageService.send(player, generator.notOwner, Placeholder.unparsed("owner", ownerName(stand)));
            }
            return;
        }
        if (BossItems.is(player.getInventory().getItem(event.getHand()), BossItemType.COOLANT_CELL)) {
            event.setCancelled(true); // otherwise the stand would just hold it
            installCoolant(player, stand, event.getHand());
            return;
        }
        if (!player.isSneaking()) return; // normal right-click dresses the stand
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        int stored = stored(stand);
        if (stored <= 0) {
            MessageService.send(player, generator.nothingStored);
            return;
        }
        stand.getPersistentDataContainer().set(STORED, PersistentDataType.INTEGER, 0);
        // Paid to the stand's owner, even when an admin collects.
        pay(ownerName(stand), stored);
        refreshName(stand);
        player.playSound(stand.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        MessageService.send(player, generator.collected, Placeholder.unparsed("amount", String.valueOf(stored)));
    }

    private void installCoolant(@NotNull Player player, @NotNull ArmorStand stand, @NotNull EquipmentSlot hand) {
        BossesConfig.Coolant coolant = config.get().frostWarden.items.coolant;
        if (isCooled(stand)) {
            MessageService.send(player, coolant.alreadyInstalled);
            return;
        }
        ItemStack cell = player.getInventory().getItem(hand);
        cell.subtract();
        player.getInventory().setItem(hand, cell);
        stand.getPersistentDataContainer().set(COOLED, PersistentDataType.BYTE, (byte) 1);
        refreshName(stand);
        stand.getWorld().playSound(stand.getLocation(), Sound.BLOCK_GLASS_PLACE, 1f, 0.7f);
        stand.getWorld().spawnParticle(Particle.SNOWFLAKE, stand.getLocation().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0.03);
        MessageService.send(player, coolant.installed, Placeholder.unparsed("bonus",
                coolant.bonusPercent == Math.floor(coolant.bonusPercent) ? String.valueOf((long) coolant.bonusPercent) : String.valueOf(coolant.bonusPercent)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDress(@NotNull PlayerArmorStandManipulateEvent event) {
        ArmorStand stand = event.getRightClicked();
        if (!isGenerator(stand)) return;
        // The swap happens after this event, so show the new rate a tick later.
        stand.getScheduler().runDelayed(plugin, t -> {
            if (stand.isValid()) refreshName(stand);
        }, null, 1L);
    }

    /** Only its owner (or an admin) can break it. Explosions, fire and mobs can't. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand) || !isGenerator(stand)) return;
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player player && canUse(player, stand)) return;
        event.setCancelled(true);
    }

    /** Broken by its owner: drop the Titan Reactor item back (not a plain armor stand) and pay out what it held. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(@NotNull EntityDeathEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand) || !isGenerator(stand)) return;
        Iterator<ItemStack> drops = event.getDrops().iterator();
        while (drops.hasNext()) {
            ItemStack drop = drops.next();
            if (drop.getType() == Material.ARMOR_STAND && BossItems.typeOf(drop) == null) {
                drops.remove();
                break;
            }
        }
        event.getDrops().add(items.create(BossItemType.TITAN_STAND));
        if (isCooled(stand)) event.getDrops().add(items.create(BossItemType.COOLANT_CELL));
        int stored = stored(stand);
        if (stored > 0) pay(ownerName(stand), stored);
    }

    /** A dispenser would place a plain armor stand and eat the item. */
    @EventHandler(ignoreCancelled = true)
    public void onDispense(@NotNull BlockDispenseEvent event) {
        if (BossItems.typeOf(event.getItem()) != null) event.setCancelled(true);
    }

    // ---- Data ----

    private static boolean isCooled(@NotNull ArmorStand stand) {
        return stand.getPersistentDataContainer().has(COOLED);
    }

    private static boolean canUse(@NotNull Player player, @NotNull ArmorStand stand) {
        return player.hasPermission(ADMIN) || player.getUniqueId().toString().equals(
                stand.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING));
    }

    private static @Nullable Player owner(@NotNull ArmorStand stand) {
        String id = stand.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        try {
            return id == null ? null : Bukkit.getPlayer(UUID.fromString(id));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static @NotNull String ownerName(@NotNull ArmorStand stand) {
        String name = stand.getPersistentDataContainer().get(OWNER_NAME, PersistentDataType.STRING);
        return name == null ? "?" : name;
    }

    private static int stored(@NotNull ArmorStand stand) {
        return stand.getPersistentDataContainer().getOrDefault(STORED, PersistentDataType.INTEGER, 0);
    }
}
