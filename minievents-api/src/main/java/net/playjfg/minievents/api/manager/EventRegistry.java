package net.playjfg.minievents.api.manager;

import net.playjfg.minievents.api.event.EventFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class EventRegistry {

    private final Map<String, EventFactory> factories = new ConcurrentHashMap<>();

    public void register(@NotNull String typeId, @NotNull EventFactory factory) {
        factories.put(typeId.toLowerCase(Locale.ROOT), factory);
    }

    public void unregister(@NotNull String typeId) {
        factories.remove(typeId.toLowerCase(Locale.ROOT));
    }

    public @Nullable EventFactory getFactory(@NotNull String typeId) {
        return factories.get(typeId.toLowerCase(Locale.ROOT));
    }

    public @NotNull Set<String> getRegisteredTypes() {
        return Collections.unmodifiableSet(factories.keySet());
    }
}
