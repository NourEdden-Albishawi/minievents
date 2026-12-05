package net.playjfg.minievents.api.schedule;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.playjfg.minievents.api.config.ScheduleStateConfig;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.manager.EventManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class AutoScheduleManager {

    private final Plugin plugin;
    private final EventManager eventManager;
    private final ScheduleStateConfig stateConfig;
    private final Map<String, EventScheduleDefinition> schedules = new ConcurrentHashMap<>();
    private ScheduledTask heartbeatTask;

    public AutoScheduleManager(
            @NotNull Plugin plugin,
            @NotNull EventManager eventManager,
            @NotNull ScheduleStateConfig stateConfig
    ) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.stateConfig = stateConfig;
    }

    public void start() {
        this.heartbeatTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tick(), 20L, 20L);
    }

    public void shutdown() {
        if (heartbeatTask != null) {
            heartbeatTask.cancel();
        }
        stateConfig.save();
    }

    public void registerSchedule(@NotNull EventScheduleDefinition definition) {
        String key = definition.typeId().toLowerCase(Locale.ROOT);
        schedules.put(key, definition);

        long now = System.currentTimeMillis();
        stateConfig.nextRunTimestamps.putIfAbsent(key, now + definition.interval().toMillis());
        stateConfig.rotationIndices.putIfAbsent(key, 0);
        saveAsync();
    }

    public void unregisterSchedule(@NotNull String typeId) {
        schedules.remove(typeId.toLowerCase(Locale.ROOT));
    }

    public @NotNull Duration getTimeUntilNext(@NotNull String typeId) {
        Long next = stateConfig.nextRunTimestamps.get(typeId.toLowerCase(Locale.ROOT));
        if (next == null) return Duration.ZERO;
        long remaining = next - System.currentTimeMillis();
        return remaining > 0 ? Duration.ofMillis(remaining) : Duration.ZERO;
    }

    public @NotNull Map<String, EventScheduleDefinition> getSchedules() {
        return Collections.unmodifiableMap(schedules);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        boolean dirty = false;

        for (Map.Entry<String, EventScheduleDefinition> entry : schedules.entrySet()) {
            String key = entry.getKey();
            EventScheduleDefinition def = entry.getValue();
            long nextRun = stateConfig.nextRunTimestamps.getOrDefault(key, now + def.interval().toMillis());

            if (now < nextRun) continue;

            stateConfig.nextRunTimestamps.put(key, now + def.interval().toMillis());
            dirty = true;

            if (Bukkit.getOnlinePlayers().size() < def.minOnlinePlayers()) continue;
            if (!def.allowDuplicateActive() && eventManager.hasActiveOfType(key)) continue;

            int currentIndex = stateConfig.rotationIndices.getOrDefault(key, 0);
            EventContext context = def.contextProvider().apply(currentIndex);
            if (context == null) continue;

            stateConfig.rotationIndices.put(key, currentIndex + 1);
            eventManager.createAndStart(key, context);
        }

        if (dirty) {
            saveAsync();
        }
    }

    private void saveAsync() {
        Bukkit.getAsyncScheduler().runNow(plugin, task -> stateConfig.save());
    }
}
