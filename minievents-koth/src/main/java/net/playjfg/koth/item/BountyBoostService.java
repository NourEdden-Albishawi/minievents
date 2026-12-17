package net.playjfg.koth.item;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The server-wide 2x mob and crop drops from a Bounty Horn. Only one horn can run at a time.
 * Only natural loot is doubled: anything a mob was holding or carrying is skipped, so it can't dupe items.
 */
public final class BountyBoostService implements Listener {

    private final Plugin plugin;
    private final Supplier<KothConfig> config;

    /** 0 = no boost. Read from every region thread, so it's atomic. */
    private final AtomicLong boostEndsAtMillis = new AtomicLong();
    private volatile @Nullable ScheduledTask endTask;

    public BountyBoostService(@NotNull Plugin plugin, @NotNull Supplier<KothConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    /** Starts the boost. False if one is already running, so horns never stack. */
    public boolean tryActivate(@NotNull Duration duration) {
        long now = System.currentTimeMillis();
        long current = boostEndsAtMillis.get();
        if (current > now) return false;
        long endsAt = now + duration.toMillis();
        if (!boostEndsAtMillis.compareAndSet(current, endsAt)) return false;

        ScheduledTask previous = endTask;
        if (previous != null) previous.cancel();
        long ticks = Math.max(1, duration.toMillis() / 50);
        endTask = Bukkit.getGlobalRegionScheduler().runDelayed(plugin, task -> {
            // A late task must not end a newer horn's boost.
            if (boostEndsAtMillis.compareAndSet(endsAt, 0)) {
                MessageService.broadcast(config.get().itemMessages.bountyHornEnded);
            }
        }, ticks);
        return true;
    }

    public boolean isActive() {
        return boostEndsAtMillis.get() > System.currentTimeMillis();
    }

    public long remainingMillis() {
        return Math.max(0, boostEndsAtMillis.get() - System.currentTimeMillis());
    }

    /** On plugin disable: the boost doesn't survive a restart. */
    public void shutdown() {
        ScheduledTask task = endTask;
        if (task != null) task.cancel();
        endTask = null;
        boostEndsAtMillis.set(0);
    }

    /** "15m" or "4m 30s", for messages. */
    public static @NotNull String format(long millis) {
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis);
        long seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;
        if (minutes == 0) return seconds + "s";
        return seconds == 0 ? minutes + "m" : minutes + "m " + seconds + "s";
    }

    // ---- Mobs ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobDeath(@NotNull EntityDeathEvent event) {
        if (!isActive()) return;
        LivingEntity entity = event.getEntity();
        // Players, and mobs with inventories (donkeys, villagers, piglins...) drop what they were given.
        if (entity instanceof Player || entity instanceof InventoryHolder) return;
        if (config.get().itemOptions.bountySkipSpawnerMobs
                && entity.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER) return;

        List<ItemStack> worn = equipmentOf(entity.getEquipment());
        List<ItemStack> extra = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) {
            if (isDoubleable(drop) && worn.stream().noneMatch(drop::isSimilar)) extra.add(drop.clone());
        }
        event.getDrops().addAll(extra);
    }

    private static @NotNull List<ItemStack> equipmentOf(@Nullable EntityEquipment equipment) {
        if (equipment == null) return List.of();
        List<ItemStack> worn = new ArrayList<>(6);
        for (ItemStack stack : equipment.getArmorContents()) if (stack != null && !stack.isEmpty()) worn.add(stack);
        if (!equipment.getItemInMainHand().isEmpty()) worn.add(equipment.getItemInMainHand());
        if (!equipment.getItemInOffHand().isEmpty()) worn.add(equipment.getItemInOffHand());
        return worn;
    }

    // ---- Crops ----

    /** BlockBreakEvent can't change drops, so this doubles them once the server has worked them out. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCropDrop(@NotNull BlockDropItemEvent event) {
        if (!isActive()) return;
        BlockData data = event.getBlockState().getBlockData();
        if (!isCrop(data.getMaterial()) || !(data instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;

        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (!isDoubleable(stack)) continue;
            stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() * 2));
            item.setItemStack(stack);
        }
    }

    private static boolean isCrop(@NotNull Material material) {
        return Tag.CROPS.isTagged(material) || material == Material.NETHER_WART || material == Material.COCOA;
    }

    private static boolean isDoubleable(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && KothItems.typeOf(stack) == null && !KothItems.isSoulbound(stack);
    }
}
