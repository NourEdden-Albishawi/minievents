package net.playjfg.minievents.api.event;

import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;

public record EventContext(
        @NotNull Location anchorLocation,
        @Nullable String presetId,
        int rotationIndex,
        @NotNull Map<String, Object> metadata
) {
    public EventContext(@NotNull Location anchorLocation, @Nullable String presetId) {
        this(anchorLocation, presetId, 0, Collections.emptyMap());
    }
}
