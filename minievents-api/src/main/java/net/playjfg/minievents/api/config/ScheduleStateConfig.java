package net.playjfg.minievents.api.config;

import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.annotation.Comment;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ScheduleStateConfig extends OkaeriConfig {

    @Comment("When each event runs next (saved automatically, do not edit)")
    public Map<String, Long> nextRunTimestamps = new ConcurrentHashMap<>();

    @Comment("Which one is next in the rotation, e.g. which boss (saved automatically)")
    public Map<String, Integer> rotationIndices = new ConcurrentHashMap<>();
}
