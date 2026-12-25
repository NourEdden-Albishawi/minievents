package net.playjfg.bosses.item;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.ReactorSettings;
import net.playjfg.bosses.core.fx.Effects;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Stage;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The Shards Reactor (item id titan_stand), a shard generator. It's an armor stand that remembers its owner and how many
 * shards it holds in its own data, so it survives restarts. Each loaded one runs a timer on its own thread: alone it
 * makes a few shards a minute, and every piece of boss armor in it adds more.
 * Only the owner (or an admin) can open its menu ({@link ReactorMenu}) or break it.
 */
public final class ShardsReactorListener implements Listener {

    private static final NamespacedKey OWNER = new NamespacedKey("bosses", "stand_owner");
    private static final NamespacedKey OWNER_NAME = new NamespacedKey("bosses", "stand_owner_name");
    private static final NamespacedKey STORED = new NamespacedKey("bosses", "stand_stored");

    private static final String ADMIN = "bosses.admin";
    private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final List<EquipmentSlot> HANDS = List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND);

    private final Plugin plugin;
    private final Effects fx;
    private final Supplier<BossesConfig> config;
    private final BossItems items;
    private final ShardsReactorLook look;
    private final ReactorMenu menu;
    /** Stands with a running timer, so a stand never gets two. */
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    /** @param usesPack which players see the 3D model */
    public ShardsReactorListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossItems items,
                              @NotNull Predicate<Player> usesPack) {
        this.look = new ShardsReactorLook(plugin, usesPack);
        this.plugin = plugin;
        this.fx = new Effects(Stage.world(plugin));
        this.config = config;
        this.items = items;
        this.menu = new ReactorMenu(plugin, config, items, this);
    }

    /** The reactor's menu, which has its own events. */
    public @NotNull Listener menu() {
        return menu;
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
        if (config.get().reactor.customLook) look.dress(stand);
        MessageService.send(player, config.get().reactor.placed);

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
        long period = Math.max(1, config.get().reactor.intervalSeconds) * 20L;
        // Retired (unloaded or removed): forget it, the next load starts a new timer.
        if (stand.getScheduler().runAtFixedRate(plugin, t -> generate(stand), () -> running.remove(id), period, period) == null) {
            running.remove(id);
            return;
        }
        for (EquipmentSlot slot : ARMOR) {
            ItemStack worn = stand.getEquipment().getItem(slot);
            if (items.refresh(worn)) stand.getEquipment().setItem(slot, worn);
        }
        refreshName(stand);
        stand.getScheduler().runAtFixedRate(plugin, t -> updateLook(stand), null, 1L, ShardsReactorLook.UPDATE_TICKS);
    }

    private void updateLook(@NotNull ArmorStand stand) {
        if (!stand.isValid()) return;
        ReactorSettings generator = config.get().reactor;
        // Paid out straight away, it's never full. All lights then just mean that it runs.
        int lights = generator.autoDeposit || generator.maxStored <= 0 ? 4
                : (int) Math.ceil(4.0 * stored(stand) / generator.maxStored);
        look.update(stand, generator.customLook, Math.clamp(lights, 0, 4));
    }

    /** Broken or unloaded: its look goes with it. */
    @EventHandler
    public void onRemove(@NotNull EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof ArmorStand stand) look.forget(stand.getUniqueId());
    }

    // ---- Generating ----

    private void generate(@NotNull ArmorStand stand) {
        if (!stand.isValid()) return;
        ReactorSettings generator = config.get().reactor;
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
        // New shards jump out of it.
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location core = stand.getLocation().add(0, 1.2, 0);
        for (int i = 0; i < 3; i++) {
            Location to = core.clone().add(random.nextDouble(-0.8, 0.8), random.nextDouble(0.5, 1.1), random.nextDouble(-0.8, 0.8));
            fx.fly(core, to, 10, 0.4f, Look.item(ItemStack.of(Material.AMETHYST_SHARD)));
        }
    }

    /** Shards per minute: the reactor itself plus each piece of boss armor in its own slot. */
    private int rate(@NotNull ArmorStand stand, @NotNull ReactorSettings generator) {
        int rate = generator.standRate;
        EntityEquipment equipment = stand.getEquipment();
        if (BossItems.is(equipment.getHelmet(), BossItemType.TITAN_HELMET)) rate += generator.helmetRate;
        if (BossItems.is(equipment.getChestplate(), BossItemType.TITAN_CHESTPLATE)) rate += generator.chestplateRate;
        if (BossItems.is(equipment.getLeggings(), BossItemType.TITAN_LEGGINGS)) rate += generator.leggingsRate;
        if (BossItems.is(equipment.getBoots(), BossItemType.TITAN_BOOTS)) rate += generator.bootsRate;
        return Math.max(0, rate);
    }

    void refreshName(@NotNull ArmorStand stand) {
        stand.customName(MessageService.parse(config.get().reactor.nameTag, tags(stand)));
        stand.setCustomNameVisible(true);
    }

    @NotNull TagResolver tags(@NotNull ArmorStand stand) {
        ReactorSettings generator = config.get().reactor;
        return TagResolver.resolver(
                Placeholder.unparsed("owner", ownerName(stand)),
                Placeholder.unparsed("rate", String.valueOf(rate(stand, generator))),
                Placeholder.unparsed("stored", String.valueOf(stored(stand))),
                Placeholder.unparsed("max", String.valueOf(generator.maxStored)));
    }

    private void pay(@NotNull String playerName, int amount) {
        String command = config.get().reactor.payCommand
                .replace("%player%", playerName)
                .replace("%amount%", String.valueOf(amount));
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
    }

    // ---- Owner actions ----

    /** A click on its click box is a click on the reactor. */
    private @Nullable ArmorStand reactor(@NotNull Entity clicked) {
        return isGenerator(clicked) ? (ArmorStand) clicked : look.standOf(clicked);
    }

    /** Hitting the click box hits the stand in it, with everything that usually comes with that. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(@NotNull PrePlayerAttackEntityEvent event) {
        ArmorStand stand = look.standOf(event.getAttacked());
        if (stand == null) return;
        event.setCancelled(true);
        event.getPlayer().attack(stand);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(@NotNull PlayerInteractAtEntityEvent event) {
        ArmorStand stand = reactor(event.getRightClicked());
        if (stand == null) return;
        Player player = event.getPlayer();
        event.setCancelled(true); // never dressed by hand
        if (event.getHand() != EquipmentSlot.HAND || player.getGameMode() == GameMode.SPECTATOR) return;
        if (!canUse(player, stand)) {
            MessageService.send(player, config.get().reactor.notOwner, Placeholder.unparsed("owner", ownerName(stand)));
            return;
        }
        // Older versions let them hold things, and the menu has no place for that.
        for (EquipmentSlot hand : HANDS) {
            ItemStack held = stand.getEquipment().getItem(hand).clone();
            if (held.isEmpty()) continue;
            stand.getEquipment().setItem(hand, null);
            BossItems.giveNow(player, held, held.getAmount());
        }
        menu.open(player, stand);
    }

    /** Things like name tags and leads. */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(@NotNull PlayerInteractEntityEvent event) {
        if (isGenerator(event.getRightClicked())) event.setCancelled(true);
    }

    /** Pays out what's stored. On the stand's thread. */
    void collect(@NotNull Player player, @NotNull ArmorStand stand) {
        ReactorSettings generator = config.get().reactor;
        int stored = stored(stand);
        if (stored <= 0) {
            MessageService.send(player, generator.nothingStored);
            return;
        }
        stand.getPersistentDataContainer().set(STORED, PersistentDataType.INTEGER, 0);
        // Paid to the stand's owner, even when an admin collects.
        pay(ownerName(stand), stored);
        player.playSound(stand.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        MessageService.send(player, generator.collected, Placeholder.unparsed("amount", String.valueOf(stored)));
    }

    /** Turns it back into an item. What was in it goes to the player, the shards to its owner. On the stand's thread. */
    void pickUp(@NotNull Player player, @NotNull ArmorStand stand) {
        int stored = stored(stand);
        stand.getPersistentDataContainer().set(STORED, PersistentDataType.INTEGER, 0);
        List<ItemStack> inside = new ArrayList<>();
        for (EquipmentSlot slot : ARMOR) {
            ItemStack worn = stand.getEquipment().getItem(slot).clone();
            stand.getEquipment().setItem(slot, null);
            if (!worn.isEmpty()) inside.add(worn);
        }
        stand.remove();

        BossItems.giveNow(player, items.create(BossItemType.TITAN_STAND), 1);
        for (ItemStack worn : inside) BossItems.giveNow(player, worn, worn.getAmount());
        if (stored > 0) pay(ownerName(stand), stored);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.4f);
        MessageService.send(player, config.get().reactor.pickedUp);
    }

    /** In case another plugin lets the click through. */
    @EventHandler(ignoreCancelled = true)
    public void onDress(@NotNull PlayerArmorStandManipulateEvent event) {
        if (isGenerator(event.getRightClicked())) event.setCancelled(true);
    }

    /** Only its owner (or an admin) can break it. Explosions, fire and mobs can't. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand) || !isGenerator(stand)) return;
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player player && canUse(player, stand)) return;
        event.setCancelled(true);
    }

    /** Broken by its owner: drop the Shards Reactor item back (not a plain armor stand) and pay out what it held. */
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

        int stored = stored(stand);
        if (stored > 0) pay(ownerName(stand), stored);
    }

    /** A dispenser would place a plain armor stand and eat the item. */
    @EventHandler(ignoreCancelled = true)
    public void onDispense(@NotNull BlockDispenseEvent event) {
        if (BossItems.typeOf(event.getItem()) != null) event.setCancelled(true);
    }

    // ---- Data ----

    static boolean canUse(@NotNull Player player, @NotNull ArmorStand stand) {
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
