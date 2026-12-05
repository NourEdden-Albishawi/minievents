package net.playjfg.minievents.api.config;

import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.annotation.Comment;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ScheduleStateConfig extends OkaeriConfig {

    @Comment("Next execution epoch millis per event type (persists across restarts)")
    public Map<String, Long> nextRunTimestamps = new ConcurrentHashMap<>();

    @Comment("Current rotation index per event type (e.g., boss rotation order)")
    public Map<String, Integer> rotationIndices = new ConcurrentHashMap<>();
}
