package net.playjfg.minievents.api;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.playjfg.minievents.api.command.MiniEventCommands;
import net.playjfg.minievents.api.config.ApiConfig;
import net.playjfg.minievents.api.config.ConfigLoader;
import net.playjfg.minievents.api.config.Reloadable;
import net.playjfg.minievents.api.config.ScheduleStateConfig;
import net.playjfg.minievents.api.manager.EventManager;
import net.playjfg.minievents.api.manager.EventRegistry;
import net.playjfg.minievents.api.module.ModuleManager;
import net.playjfg.minievents.api.module.ModulesMenu;
import net.playjfg.minievents.events.dragonegg.DragonEggModule;
import net.playjfg.minievents.api.placeholder.MiniEventsPlaceholderExpansion;
import net.playjfg.minievents.api.schedule.AutoScheduleManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.incendo.cloud.annotations.AnnotationParser;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class MiniEventsPlugin extends JavaPlugin {

    private ApiConfig apiConfig;
    private ScheduleStateConfig stateConfig;
    private EventRegistry registry;
    private EventManager manager;
    private AutoScheduleManager scheduleManager;
    private ModuleManager modules;
    private ModulesMenu modulesMenu;
    private PaperCommandManager<CommandSourceStack> commandManager;
    private AnnotationParser<CommandSourceStack> annotationParser;
    private final List<Reloadable> reloadHooks = new CopyOnWriteArrayList<>();

    @Override
    public void onEnable() {
        this.apiConfig = ConfigLoader.load(getDataFolder().toPath().resolve("config.yml"), ApiConfig.class);
        this.stateConfig = ConfigLoader.load(getDataFolder().toPath().resolve("schedule-state.yml"), ScheduleStateConfig.class);

        this.registry = new EventRegistry();
        this.manager = new EventManager(this, registry);
        this.scheduleManager = new AutoScheduleManager(this, manager, stateConfig);

        this.commandManager = PaperCommandManager.builder()
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(this);
        this.annotationParser = new AnnotationParser<>(commandManager, CommandSourceStack.class);

        this.modules = new ModuleManager(this);
        this.modulesMenu = new ModulesMenu(this, modules);
        getServer().getPluginManager().registerEvents(modulesMenu, this);

        MiniEventsAPI.init(this);
        annotationParser.parse(new MiniEventCommands(this, registry, manager, scheduleManager));

        // Our events. Each one stays off until an admin turns it on in /minievent modules.
        modules.register(new DragonEggModule(this));
        scheduleManager.start();

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new MiniEventsPlaceholderExpansion(this, manager, scheduleManager).register();
            getLogger().info("Hooked into PlaceholderAPI (%minievents_*%).");
        }

        getLogger().info("MiniEvents enabled with " + modules.all().size() + " module(s).");
    }

    @Override
    public void onDisable() {
        if (modules != null) modules.shutdown();
        if (scheduleManager != null) scheduleManager.shutdown();
        if (manager != null) manager.shutdownAll();
    }

    public void registerReloadHook(@NotNull Reloadable hook) {
        reloadHooks.add(hook);
    }

    public int reloadAll() {
        apiConfig.load(true);
        stateConfig.load(true);
        int count = 1;
        for (Reloadable hook : reloadHooks) {
            hook.onReload();
            count++;
        }
        return count;
    }

    public ApiConfig getApiConfig() { return apiConfig; }
    public EventRegistry getRegistry() { return registry; }
    public ModuleManager getModules() { return modules; }
    public ModulesMenu getModulesMenu() { return modulesMenu; }
    public EventManager getManager() { return manager; }
    public AutoScheduleManager getScheduleManager() { return scheduleManager; }
    public PaperCommandManager<CommandSourceStack> getCommandManager() { return commandManager; }
    public AnnotationParser<CommandSourceStack> getAnnotationParser() { return annotationParser; }
}
