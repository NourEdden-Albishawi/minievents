package net.playjfg.minievents.api.zone;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.playjfg.minievents.api.event.MiniEvent;
import org.bukkit.Location;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.StampedLock;

public final class SpatialZoneIndex {

    private final Long2ObjectOpenHashMap<List<MiniEvent>> chunkMap = new Long2ObjectOpenHashMap<>();
    private final StampedLock lock = new StampedLock();

    public void register(@NotNull MiniEvent event) {
        BoundingBox box = event.getBoundingBox();
        if (box == null || event.getAnchorLocation().getWorld() == null) return;

        UUID worldId = event.getAnchorLocation().getWorld().getUID();
        int minChunkX = ((int) Math.floor(box.getMinX())) >> 4;
        int maxChunkX = ((int) Math.floor(box.getMaxX())) >> 4;
        int minChunkZ = ((int) Math.floor(box.getMinZ())) >> 4;
        int maxChunkZ = ((int) Math.floor(box.getMaxZ())) >> 4;

        long stamp = lock.writeLock();
        try {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    long key = packChunkKey(worldId, cx, cz);
                    chunkMap.computeIfAbsent(key, k -> new ArrayList<>(2)).add(event);
                }
            }
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    public void unregister(@NotNull MiniEvent event) {
        long stamp = lock.writeLock();
        try {
            chunkMap.values().forEach(list -> list.removeIf(e -> e.getInstanceId().equals(event.getInstanceId())));
            chunkMap.values().removeIf(List::isEmpty);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    public @Nullable MiniEvent getEventAt(@NotNull Location loc) {
        if (loc.getWorld() == null) return null;
        long key = packChunkKey(loc.getWorld().getUID(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4);

        // Lock while reading so it never reads half-written data.
        long stamp = lock.readLock();
        MiniEvent match;
        try {
            match = findMatch(chunkMap.get(key), loc);
        } finally {
            lock.unlockRead(stamp);
        }
        return match;
    }

    private @Nullable MiniEvent findMatch(@Nullable List<MiniEvent> candidates, @NotNull Location loc) {
        if (candidates == null) return null;
        for (int i = 0; i < candidates.size(); i++) {
            MiniEvent event = candidates.get(i);
            BoundingBox box = event.getBoundingBox();
            // Also check the world, so two worlds at the same spot never mix up.
            if (box != null && loc.getWorld().equals(event.getAnchorLocation().getWorld())
                    && box.contains(loc.getX(), loc.getY(), loc.getZ())) {
                return event;
            }
        }
        return null;
    }

    private static long packChunkKey(@NotNull UUID worldId, int chunkX, int chunkZ) {
        long chunkLong = (((long) chunkX) << 32) | (chunkZ & 0xffffffffL);
        return chunkLong ^ worldId.getMostSignificantBits();
    }
}
