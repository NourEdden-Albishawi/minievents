package net.playjfg.koth;

import net.playjfg.koth.command.KothCommand;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.reward.RewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.libs.okaeri.configs.ConfigManager;
import net.playjfg.minievents.libs.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.logging.Level;

/**
 * Starts KOTH: loads the config, adds the module to MiniEvents and registers /koth.
 * The game itself only runs while the module is turned on in /minievent modules.
 */
public final class KothPlugin extends JavaPlugin {

    private KothConfig settings;
    private KothModule module;

    @Override
    public void onEnable() {
        settings = ConfigManager.create(KothConfig.class, it -> {
            it.withConfigurer(new YamlSnakeYamlConfigurer());
            it.withBindFile(new File(getDataFolder(), "config.yml"));
            it.withRemoveOrphans(true);
            it.saveDefaults();
            it.load(true);
        });

        RewardService rewards = new RewardService(this, this::settings);
        module = new KothModule(this::settings, rewards);

        // MiniEvents turns it on again if it was on before the restart.
        MiniEventsAPI.getPlugin().getModules().register(module);

        MiniEventsAPI.getPlugin().getAnnotationParser().parse(new KothCommand(this, module));

    }

    @Override
    public void onDisable() {
        if (module != null) module.disable();
    }

    public @NotNull KothConfig settings() {
        return settings;
    }

    /** Reads config.yml again. If it's broken, this throws and the old settings stay. */
    public void reloadKoth() {
        settings.load(true);
        module.reload();
    }

    /** Saves new zone corners for a specific arena ID off the main thread. */
    public void saveZone(@NotNull String arenaId, @NotNull Location pos1, @NotNull Location pos2) {
        String key = arenaId.toLowerCase();
        if (settings.arenas == null) {
            settings.arenas = new LinkedHashMap<>();
        }

        KothConfig.Arena arena = settings.arenas.computeIfAbsent(key, id -> {
            KothConfig.Arena created = new KothConfig.Arena();
            created.name = "<gold>" + arenaId;
            return created;
        });

        arena.world = pos1.getWorld().getName();
        arena.pos1 = pos1.getBlockX() + "," + pos1.getBlockY() + "," + pos1.getBlockZ();
        arena.pos2 = pos2.getBlockX() + "," + pos2.getBlockY() + "," + pos2.getBlockZ();

        Bukkit.getAsyncScheduler().runNow(this, task -> {
            try {
                settings.save();
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Could not save config.yml", ex);
            }
        });
    }
}
