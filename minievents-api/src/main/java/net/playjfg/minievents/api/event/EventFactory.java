package net.playjfg.minievents.api.event;

import org.jetbrains.annotations.NotNull;

@FunctionalInterface
public interface EventFactory {
    @NotNull MiniEvent create(@NotNull EventContext context);
}
