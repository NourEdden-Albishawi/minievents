package net.playjfg.koth;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.playjfg.koth.command.KothCommand;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.reward.RewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;

/**
 * Starts KOTH: loads the config, adds the module to MiniEvents and registers /koth.
 * The game itself only runs while the module is turned on in /minievent modules.
 */
public final class KothPlugin extends JavaPlugin {

    /** The current settings. Swapped as a whole on reload, read by everyone through settings(). */
    private volatile KothConfig settings;
    private KothModule module;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = KothConfig.load(getConfig());

        RewardService rewards = new RewardService(this, this::settings);
        module = new KothModule(this::settings, rewards);

        // MiniEvents turns it on again if it was on before the restart.
        MiniEventsAPI.getPlugin().getModules().register(module);

        KothCommand command = new KothCommand(this, module);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> event.registrar().register(command.build(), "King of the Hill admin commands"));
    }

    @Override
    public void onDisable() {
        // Stop any game and remove KOTH from MiniEvents, so nothing is left behind.
        if (module != null) module.disable();
    }

    public @NotNull KothConfig settings() {
        return settings;
    }

    /** Reads config.yml again. If it's broken, this throws and the old settings stay. */
    public void reloadKoth() {
        reloadConfig();
        settings = KothConfig.load(getConfig());
        module.reload();
    }

    /** Saves new zone corners. The settings update right away, the file is written off the main thread. */
    public void saveZone(@NotNull Location pos1, @NotNull Location pos2) {
        getConfig().set("zone.world", pos1.getWorld().getName());
        getConfig().set("zone.pos1", pos1.getBlockX() + "," + pos1.getBlockY() + "," + pos1.getBlockZ());
        getConfig().set("zone.pos2", pos2.getBlockX() + "," + pos2.getBlockY() + "," + pos2.getBlockZ());
        settings = KothConfig.load(getConfig());

        String yaml = getConfig().saveToString();
        Bukkit.getAsyncScheduler().runNow(this, task -> {
            try {
                Files.writeString(getDataFolder().toPath().resolve("config.yml"), yaml, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                getLogger().log(Level.WARNING, "Could not save config.yml", ex);
            }
        });
    }
}
