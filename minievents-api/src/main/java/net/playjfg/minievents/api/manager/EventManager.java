package net.playjfg.minievents.api.manager;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.playjfg.minievents.api.event.*;
import net.playjfg.minievents.api.zone.SpatialZoneIndex;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class EventManager {

    private final Plugin plugin;
    private final EventRegistry registry;
    private final Map<UUID, ActiveEventHandle> activeEvents = new ConcurrentHashMap<>();
    private final Map<String, MiniEvent> activeByType = new ConcurrentHashMap<>();
    private final SpatialZoneIndex zoneIndex = new SpatialZoneIndex();

    public EventManager(@NotNull Plugin plugin, @NotNull EventRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
    }

    public @Nullable MiniEvent createAndStart(@NotNull String typeId, @NotNull EventContext context) {
        EventFactory factory = registry.getFactory(typeId);
        if (factory == null) return null;

        MiniEvent event = factory.create(context);
        startEvent(event, context);
        return event;
    }

    public void startEvent(@NotNull MiniEvent event, @NotNull EventContext context) {
        UUID id = event.getInstanceId();
        if (activeEvents.containsKey(id)) return;

        Entity anchorEntity = event.getAnchorEntity();
        Location anchorLoc = event.getAnchorLocation();

        Runnable startAndSchedule = () -> {
            event.setState(EventState.ACTIVE);
            event.onStart(context);
            zoneIndex.register(event);
            activeByType.put(event.getTypeId().toLowerCase(Locale.ROOT), event);

            AtomicLong elapsed = new AtomicLong(0);
            ScheduledTask task;

            if (anchorEntity != null && anchorEntity.isValid()) {
                task = anchorEntity.getScheduler().runAtFixedRate(plugin, scheduled -> {
                    if (event.getState() != EventState.ACTIVE) {
                        scheduled.cancel();
                        return;
                    }
                    event.onTick(elapsed.addAndGet(event.getTickInterval()));
                }, () -> stopEvent(id, EndReason.CANCELLED), event.getTickInterval(), event.getTickInterval());
            } else {
                task = Bukkit.getRegionScheduler().runAtFixedRate(plugin, anchorLoc, scheduled -> {
                    if (event.getState() != EventState.ACTIVE) {
                        scheduled.cancel();
                        return;
                    }
                    event.onTick(elapsed.addAndGet(event.getTickInterval()));
                }, event.getTickInterval(), event.getTickInterval());
            }

            if (task != null) {
                activeEvents.put(id, new ActiveEventHandle(event, task));
            }
        };

        if (anchorEntity != null) {
            anchorEntity.getScheduler().run(plugin, t -> startAndSchedule.run(), null);
        } else {
            Bukkit.getRegionScheduler().run(plugin, anchorLoc, t -> startAndSchedule.run());
        }
    }

    public boolean stopEvent(@NotNull UUID instanceId, @NotNull EndReason reason) {
        ActiveEventHandle handle = activeEvents.remove(instanceId);
        if (handle == null) return false;

        MiniEvent event = handle.event();
        event.setState(EventState.ENDING);
        handle.task().cancel();
        zoneIndex.unregister(event);
        activeByType.remove(event.getTypeId().toLowerCase(Locale.ROOT), event);

        Runnable cleanup = () -> {
            try {
                event.onEnd(reason);
            } finally {
                event.setState(EventState.ENDED);
            }
        };

        Entity anchorEntity = event.getAnchorEntity();
        if (anchorEntity != null && anchorEntity.isValid()) {
            anchorEntity.getScheduler().run(plugin, t -> cleanup.run(), cleanup);
        } else {
            Bukkit.getRegionScheduler().run(plugin, event.getAnchorLocation(), t -> cleanup.run());
        }
        return true;
    }

    public int stopAllByType(@NotNull String typeId, @NotNull EndReason reason) {
        int stopped = 0;
        for (ActiveEventHandle handle : activeEvents.values()) {
            if (handle.event().getTypeId().equalsIgnoreCase(typeId)) {
                if (stopEvent(handle.event().getInstanceId(), reason)) {
                    stopped++;
                }
            }
        }
        return stopped;
    }

    public @Nullable MiniEvent getActiveByType(@NotNull String typeId) {
        return activeByType.get(typeId.toLowerCase(Locale.ROOT));
    }

    public boolean hasActiveOfType(@NotNull String typeId) {
        return activeByType.containsKey(typeId.toLowerCase(Locale.ROOT));
    }

    public void shutdownAll() {
        for (UUID id : activeEvents.keySet()) {
            stopEvent(id, EndReason.SERVER_STOP);
        }
    }

    public @NotNull SpatialZoneIndex getZoneIndex() {
        return zoneIndex;
    }

    public @NotNull Collection<MiniEvent> getActiveEvents() {
        return Collections.unmodifiableCollection(activeByType.values());
    }

    private record ActiveEventHandle(MiniEvent event, ScheduledTask task) {}
}
