package net.playjfg.minievents.api.module;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * An event that admins can turn on or off in /minievent modules.
 * When it is off it does nothing and uses no resources.
 */
public interface EventModule {

    /** Short name saved in modules.yml, for example "dragonegg". Never change it. */
    @NotNull String id();

    @NotNull String displayName();

    @NotNull Material icon();

    default @NotNull List<String> description() {
        return List.of();
    }

    /** Turns the event on. If something goes wrong, throw an error and it stays off. */
    void enable() throws Exception;

    /** Turns the event off and removes everything it added. Calling it twice must be fine. */
    void disable();
}
