package net.playjfg.minievents.api.module;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Remembers which events are on or off (saved in modules.yml).
 * New events start off. Saving happens in the background so the server doesn't lag.
 */
public final class ModuleManager {

    private final Plugin plugin;
    private final File file;
    private final Map<String, EventModule> modules = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Set<String> running = ConcurrentHashMap.newKeySet();
    private final Map<String, String> lastError = new ConcurrentHashMap<>();
    private final YamlConfiguration saved;

    public ModuleManager(@NotNull Plugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "modules.yml");
        this.saved = YamlConfiguration.loadConfiguration(file);
    }

    /** Adds an event, and turns it on if it was on last time. */
    public void register(@NotNull EventModule module) {
        String id = module.id().toLowerCase(Locale.ROOT);
        modules.put(id, module);
        if (!saved.contains(id)) {
            saved.set(id, false);
            saveAsync();
        }
        if (saved.getBoolean(id)) start(module);
    }

    public @NotNull Collection<EventModule> all() {
        synchronized (modules) {
            return java.util.List.copyOf(modules.values());
        }
    }

    public @Nullable EventModule get(@NotNull String id) {
        return modules.get(id.toLowerCase(Locale.ROOT));
    }

    public boolean isEnabled(@NotNull String id) {
        return running.contains(id.toLowerCase(Locale.ROOT));
    }

    public @Nullable String lastError(@NotNull String id) {
        return lastError.get(id.toLowerCase(Locale.ROOT));
    }

    /** Turns an event on or off and saves it. Returns false if it failed to turn on. */
    public synchronized boolean set(@NotNull String id, boolean on) {
        EventModule module = get(id);
        if (module == null) return false;
        String key = module.id().toLowerCase(Locale.ROOT);
        boolean ok = true;
        if (on && !running.contains(key)) ok = start(module);
        if (!on && running.contains(key)) stop(module);
        saved.set(key, on && ok);
        saveAsync();
        return ok;
    }

    public void shutdown() {
        for (EventModule module : all()) {
            if (running.contains(module.id().toLowerCase(Locale.ROOT))) stop(module);
        }
        try {
            saved.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not save modules.yml", ex);
        }
    }

    private boolean start(EventModule module) {
        String key = module.id().toLowerCase(Locale.ROOT);
        try {
            module.enable();
            running.add(key);
            lastError.remove(key);
            plugin.getLogger().info("Module enabled: " + module.displayName());
            return true;
        } catch (Exception | LinkageError ex) {
            lastError.put(key, String.valueOf(ex.getMessage()));
            plugin.getLogger().log(Level.SEVERE, "Module " + module.displayName() + " failed to start", ex);
            try {
                module.disable();
            } catch (Exception ignored) {
                // the error was already logged above
            }
            return false;
        }
    }

    private void stop(EventModule module) {
        running.remove(module.id().toLowerCase(Locale.ROOT));
        try {
            module.disable();
            plugin.getLogger().info("Module disabled: " + module.displayName());
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Module " + module.displayName() + " failed to stop cleanly", ex);
        }
    }

    private void saveAsync() {
        String data = saved.saveToString();
        Runnable write = () -> {
            try {
                file.getParentFile().mkdirs();
                java.nio.file.Files.writeString(file.toPath(), data);
            } catch (IOException ex) {
                plugin.getLogger().log(Level.WARNING, "Could not save modules.yml", ex);
            }
        };
        if (plugin.isEnabled()) Bukkit.getAsyncScheduler().runNow(plugin, t -> write.run());
        else write.run();
    }
}
