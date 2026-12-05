package net.playjfg.minievents.api;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.playjfg.minievents.api.config.Reloadable;
import net.playjfg.minievents.api.manager.EventManager;
import net.playjfg.minievents.api.manager.EventRegistry;
import net.playjfg.minievents.api.schedule.AutoScheduleManager;
import org.incendo.cloud.annotations.AnnotationParser;
import org.incendo.cloud.paper.PaperCommandManager;
import org.jetbrains.annotations.NotNull;

public final class MiniEventsAPI {

    private static MiniEventsPlugin instance;

    private MiniEventsAPI() {}

    static void init(@NotNull MiniEventsPlugin plugin) {
        instance = plugin;
    }

    public static @NotNull MiniEventsPlugin getPlugin() {
        if (instance == null) throw new IllegalStateException("MiniEventsAPI is not initialized yet!");
        return instance;
    }

    public static @NotNull EventRegistry getRegistry() { return getPlugin().getRegistry(); }
    public static @NotNull EventManager getManager() { return getPlugin().getManager(); }
    public static @NotNull AutoScheduleManager getScheduleManager() { return getPlugin().getScheduleManager(); }
    public static @NotNull PaperCommandManager<CommandSourceStack> getCommandManager() { return getPlugin().getCommandManager(); }
    public static @NotNull AnnotationParser<CommandSourceStack> getAnnotationParser() { return getPlugin().getAnnotationParser(); }

    public static void registerReloadHook(@NotNull Reloadable hook) {
        getPlugin().registerReloadHook(hook);
    }
}
