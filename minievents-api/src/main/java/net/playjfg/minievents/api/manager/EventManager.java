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
import java.util.logging.Level;

public final class EventManager {

    private final Plugin plugin;
    private final EventRegistry registry;
    private final Map<UUID, ActiveEventHandle> activeEvents = new ConcurrentHashMap<>();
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
        // Save it now, so /stop works even if the event has not started yet.
        ActiveEventHandle handle = new ActiveEventHandle(event);
        if (activeEvents.putIfAbsent(id, handle) != null) return;

        Entity anchorEntity = event.getAnchorEntity();
        Location anchorLoc = event.getAnchorLocation();

        Runnable startAndSchedule = () -> {
            synchronized (handle) {
                if (handle.stopped) return;
                try {
                    event.setState(EventState.ACTIVE);
                    event.onStart(context);
                } catch (RuntimeException ex) {
                    plugin.getLogger().log(Level.SEVERE, "Event " + event.getTypeId() + " failed to start", ex);
                    stopEvent(id, EndReason.CANCELLED);
                    return;
                }
                zoneIndex.register(event);

                AtomicLong elapsed = new AtomicLong(0);
                long interval = Math.max(1L, event.getTickInterval());
                if (anchorEntity != null && anchorEntity.isValid()) {
                    handle.task = anchorEntity.getScheduler().runAtFixedRate(plugin, scheduled -> tick(handle, scheduled, elapsed, interval),
                            () -> stopEvent(id, EndReason.CANCELLED), interval, interval);
                } else {
                    handle.task = Bukkit.getRegionScheduler().runAtFixedRate(plugin, anchorLoc,
                            scheduled -> tick(handle, scheduled, elapsed, interval), interval, interval);
                }
            }
        };

        if (anchorEntity != null) {
            if (anchorEntity.getScheduler().run(plugin, t -> startAndSchedule.run(), () -> activeEvents.remove(id)) == null) {
                activeEvents.remove(id);
            }
        } else {
            Bukkit.getRegionScheduler().run(plugin, anchorLoc, t -> startAndSchedule.run());
        }
    }

    private void tick(ActiveEventHandle handle, ScheduledTask scheduled, AtomicLong elapsed, long interval) {
        MiniEvent event = handle.event;
        if (event.getState() != EventState.ACTIVE) {
            scheduled.cancel();
            return;
        }
        try {
            event.onTick(elapsed.addAndGet(interval));
        } catch (RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Event " + event.getTypeId() + " tick failed, stopping it", ex);
            stopEvent(event.getInstanceId(), EndReason.CANCELLED);
        }
    }

    public boolean stopEvent(@NotNull UUID instanceId, @NotNull EndReason reason) {
        ActiveEventHandle handle = activeEvents.remove(instanceId);
        if (handle == null) return false;

        MiniEvent event = handle.event;
        boolean started;
        synchronized (handle) {
            handle.stopped = true;
            started = handle.task != null;
            if (started) handle.task.cancel();
        }
        if (!started) {
            // It never started, so there is nothing to clean up.
            event.setState(EventState.ENDED);
            return true;
        }
        event.setState(EventState.ENDING);
        zoneIndex.unregister(event);

        Runnable cleanup = () -> {
            try {
                event.onEnd(reason);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Event " + event.getTypeId() + " failed to end cleanly", ex);
            } finally {
                event.setState(EventState.ENDED);
            }
        };

        if (!plugin.isEnabled()) {
            cleanup.run(); // server is shutting down, so run it right now
            return true;
        }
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
        for (ActiveEventHandle handle : List.copyOf(activeEvents.values())) {
            if (handle.event.getTypeId().equalsIgnoreCase(typeId) && stopEvent(handle.event.getInstanceId(), reason)) {
                stopped++;
            }
        }
        return stopped;
    }

    /** A running event of this type, or null if none is running. */
    public @Nullable MiniEvent getActiveByType(@NotNull String typeId) {
        for (ActiveEventHandle handle : activeEvents.values()) {
            if (handle.event.getTypeId().equalsIgnoreCase(typeId)) return handle.event;
        }
        return null;
    }

    public boolean hasActiveOfType(@NotNull String typeId) {
        return getActiveByType(typeId) != null;
    }

    public void shutdownAll() {
        for (UUID id : List.copyOf(activeEvents.keySet())) {
            stopEvent(id, EndReason.SERVER_STOP);
        }
    }

    public @NotNull SpatialZoneIndex getZoneIndex() {
        return zoneIndex;
    }

    /** All running events. */
    public @NotNull Collection<MiniEvent> getActiveEvents() {
        List<MiniEvent> out = new ArrayList<>(activeEvents.size());
        for (ActiveEventHandle handle : activeEvents.values()) out.add(handle.event);
        return Collections.unmodifiableList(out);
    }

    private static final class ActiveEventHandle {
        final MiniEvent event;
        volatile ScheduledTask task;
        volatile boolean stopped;

        ActiveEventHandle(MiniEvent event) {
            this.event = event;
        }
    }
}
