package net.playjfg.minievents.api.event;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface MiniEvent {

    @NotNull UUID getInstanceId();

    @NotNull String getTypeId();

    @NotNull String getDisplayName();

    @NotNull EventState getState();

    void setState(@NotNull EventState state);

    @NotNull Location getAnchorLocation();

    default @Nullable Entity getAnchorEntity() {
        return null;
    }

    default @Nullable BoundingBox getBoundingBox() {
        return null;
    }

    default long getTickInterval() {
        return 20L;
    }

    default @Nullable String getPlaceholder(@NotNull String key) {
        return null;
    }

    void onStart(@NotNull EventContext context);

    void onTick(long elapsedTicks);

    void onEnd(@NotNull EndReason reason);
}
