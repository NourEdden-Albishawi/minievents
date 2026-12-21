package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.module.EventModule;
import net.playjfg.minievents.api.schedule.EventScheduleDefinition;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * The Titan's on/off switch in /minievent modules.
 * While it's off, the Titan isn't registered anywhere and uses nothing.
 */
public final class TitanModule implements EventModule {

    /** Why /titan start can fail, so the command can tell the admin. */
    public enum StartResult {
        STARTED,
        MODULE_OFF,
        ALREADY_RUNNING,
        NO_SPAWNS,
        SPAWN_NOT_FOUND,
        WORLD_MISSING
    }

    private record PendingSpawn(@NotNull String name, @NotNull Location location) {}

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRewardService rewards;
    private final TitanAnchorItem anchor;
    private final Map<UUID, TitanEvent> bossesByEntity = new ConcurrentHashMap<>();
    private volatile boolean enabled;

    /** The spawn chosen for the event that is about to be built. */
    private volatile @Nullable PendingSpawn pending;

    public TitanModule(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRewardService rewards,
                       @NotNull TitanAnchorItem anchor) {
        this.plugin = plugin;
        this.config = config;
        this.rewards = rewards;
        this.anchor = anchor;
    }

    @Override public @NotNull String id() { return TitanEvent.TYPE_ID; }
    @Override public @NotNull String displayName() { return "Titan Boss"; }
    @Override public @NotNull Material icon() { return Material.IRON_BLOCK; }

    @Override
    public @NotNull List<String> description() {
        return List.of("A titanium world boss.", "Top 3 damage dealers get Boss Keys.", "Setup: /titan");
    }

    @Override
    public synchronized void enable() {
        if (enabled) return;
        MiniEventsAPI.getRegistry().register(TitanEvent.TYPE_ID, context -> {
            PendingSpawn spawn = pending;
            pending = null;
            String name = spawn != null ? spawn.name() : "spawn";
            return new TitanEvent(plugin, config.get().titan, name, context.anchorLocation(), rewards, anchor, this);
        });
        registerSchedule();
        enabled = true;
    }

    @Override
    public synchronized void disable() {
        if (!enabled) return;
        enabled = false;
        MiniEventsAPI.getManager().stopAllByType(TitanEvent.TYPE_ID, EndReason.CANCELLED);
        MiniEventsAPI.getScheduleManager().unregisterSchedule(TitanEvent.TYPE_ID);
        MiniEventsAPI.getRegistry().unregister(TitanEvent.TYPE_ID);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** After /titan reload: picks up schedule changes. A running fight keeps its old settings. */
    public synchronized void reload() {
        if (!enabled) return;
        MiniEventsAPI.getScheduleManager().unregisterSchedule(TitanEvent.TYPE_ID);
        registerSchedule();
    }

    // ---- Which entity is a boss ----

    void track(@NotNull Entity entity, @NotNull TitanEvent event) {
        bossesByEntity.put(entity.getUniqueId(), event);
    }

    void untrack(@NotNull Entity entity) {
        bossesByEntity.remove(entity.getUniqueId());
    }

    public @Nullable TitanEvent bossEvent(@NotNull Entity entity) {
        return bossesByEntity.get(entity.getUniqueId());
    }

    // ---- Starting ----

    /** Starts a fight now at a named spawn, or a random one if null (used by /titan start). */
    public synchronized @NotNull StartResult startNow(@Nullable String spawnName) {
        if (!enabled) return StartResult.MODULE_OFF;
        if (MiniEventsAPI.getManager().hasActiveOfType(TitanEvent.TYPE_ID)) return StartResult.ALREADY_RUNNING;

        Map<String, BossesConfig.SpawnPoint> spawns = config.get().titan.spawns;
        if (spawns == null || spawns.isEmpty()) return StartResult.NO_SPAWNS;

        String key;
        if (spawnName == null || spawnName.isBlank()) {
            List<String> keys = List.copyOf(spawns.keySet());
            key = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
        } else {
            key = spawnName.toLowerCase();
            if (!spawns.containsKey(key)) return StartResult.SPAWN_NOT_FOUND;
        }

        EventContext context = prepare(key, spawns.get(key));
        if (context == null) return StartResult.WORLD_MISSING;
        MiniEventsAPI.getManager().createAndStart(TitanEvent.TYPE_ID, context);
        return StartResult.STARTED;
    }

    private void registerSchedule() {
        BossesConfig.Schedule schedule = config.get().titan.schedule;
        if (!schedule.enabled) return;

        MiniEventsAPI.getScheduleManager().registerSchedule(new EventScheduleDefinition(
                TitanEvent.TYPE_ID,
                Duration.ofHours(Math.max(1, schedule.everyHours)),
                Math.max(0, schedule.minPlayers),
                false,
                this::scheduledContext
        ));
    }

    /** Scheduled runs go through the spawns in order. */
    private synchronized @Nullable EventContext scheduledContext(int rotation) {
        Map<String, BossesConfig.SpawnPoint> spawns = config.get().titan.spawns;
        if (spawns == null || spawns.isEmpty()) return null;
        List<String> keys = List.copyOf(spawns.keySet());
        String key = keys.get(Math.floorMod(rotation, keys.size()));
        return prepare(key, spawns.get(key));
    }

    private @Nullable EventContext prepare(@NotNull String name, @NotNull BossesConfig.SpawnPoint point) {
        Location location = point.toLocation();
        if (location == null) return null;
        pending = new PendingSpawn(name, location);
        return new EventContext(location, name);
    }
}
