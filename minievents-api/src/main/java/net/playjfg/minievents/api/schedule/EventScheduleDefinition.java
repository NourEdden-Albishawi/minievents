package net.playjfg.minievents.api.schedule;

import net.playjfg.minievents.api.event.EventContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.function.IntFunction;

public record EventScheduleDefinition(
        @NotNull String typeId,
        @NotNull Duration interval,
        int minOnlinePlayers,
        boolean allowDuplicateActive,
        @NotNull IntFunction<@Nullable EventContext> contextProvider
) {}
