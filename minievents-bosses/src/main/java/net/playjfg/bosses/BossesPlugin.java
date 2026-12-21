package net.playjfg.bosses;

import net.playjfg.bosses.command.TitanCommand;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.titan.TitanListener;
import net.playjfg.bosses.titan.TitanModule;
import net.playjfg.bosses.titan.TitanSpawnerListener;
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
 * Loads the bosses config and adds each boss to /minievent modules.
 * A boss only runs while its module is turned on.
 */
public final class BossesPlugin extends JavaPlugin {

    private BossesConfig settings;
    private TitanModule titan;

    @Override
    public void onEnable() {
        settings = ConfigManager.create(BossesConfig.class, it -> {
            it.withConfigurer(new YamlSnakeYamlConfigurer());
            it.withBindFile(new File(getDataFolder(), "config.yml"));
            it.withRemoveOrphans(true);
            it.saveDefaults();
            it.load(true);
        });

        TitanAnchorItem anchor = new TitanAnchorItem(this, this::settings);
        BossRewardService rewards = new BossRewardService(this, this::settings, anchor);
        titan = new TitanModule(this, this::settings, rewards, anchor);

        // MiniEvents turns it on again if it was on before the restart.
        MiniEventsAPI.getPlugin().getModules().register(titan);

        getServer().getPluginManager().registerEvents(new TitanListener(titan, this::settings), this);
        // Loot spawners stay after the fight, so this listens even while the module is off.
        getServer().getPluginManager().registerEvents(new TitanSpawnerListener(this, this::settings), this);
        MiniEventsAPI.getPlugin().getAnnotationParser().parse(new TitanCommand(this, titan, anchor));
    }

    @Override
    public void onDisable() {
        if (titan != null) titan.disable();
    }

    public @NotNull BossesConfig settings() {
        return settings;
    }

    /** Reads config.yml again. If it's broken, this throws and the old settings stay. */
    public void reloadBosses() {
        settings.load(true);
        titan.reload();
    }

    /** Saves the player's spot as a Titan spawn, off the main thread. */
    public void saveTitanSpawn(@NotNull String name, @NotNull Location location) {
        BossesConfig.Titan config = settings.titan;
        if (config.spawns == null) config.spawns = new LinkedHashMap<>();
        else config.spawns = new LinkedHashMap<>(config.spawns);
        config.spawns.put(name.toLowerCase(), new BossesConfig.SpawnPoint(
                location.getWorld().getName(), location.getBlockX() + 0.5, location.getBlockY(), location.getBlockZ() + 0.5));
        saveAsync();
    }

    /** @return false if there was no spawn with that name. */
    public boolean deleteTitanSpawn(@NotNull String name) {
        BossesConfig.Titan config = settings.titan;
        if (config.spawns == null || !config.spawns.containsKey(name.toLowerCase())) return false;
        config.spawns = new LinkedHashMap<>(config.spawns);
        config.spawns.remove(name.toLowerCase());
        saveAsync();
        return true;
    }

    private void saveAsync() {
        Bukkit.getAsyncScheduler().runNow(this, task -> {
            try {
                settings.save();
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Could not save config.yml", ex);
            }
        });
    }
}
