package net.playjfg.bosses;

import net.playjfg.bosses.command.BossCommand;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.BossItemListener;
import net.playjfg.bosses.item.BossRecipes;
import net.playjfg.bosses.item.TitanStandListener;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.item.FrostLanternListener;
import net.playjfg.bosses.item.WhetstoneListener;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.core.BossListener;
import net.playjfg.bosses.core.BossModule;
import net.playjfg.bosses.core.BossPlaceholders;
import net.playjfg.bosses.core.BossRegistry;
import net.playjfg.bosses.core.BossSettings;
import net.playjfg.bosses.reaver.ReaverModule;
import net.playjfg.bosses.titan.TitanEvent;
import net.playjfg.bosses.titan.TitanModule;
import net.playjfg.bosses.titan.TitanSpawnerListener;
import net.playjfg.bosses.warden.WardenModule;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.libs.okaeri.configs.ConfigManager;
import net.playjfg.minievents.libs.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Loads the bosses config and adds each boss to /minievent modules.
 * A boss only runs while its module is turned on.
 */
public final class BossesPlugin extends JavaPlugin {

    private BossesConfig settings;
    private final BossRegistry bosses = new BossRegistry();
    private BossRecipes recipes;

    @Override
    public void onEnable() {
        settings = ConfigManager.create(BossesConfig.class, it -> {
            it.withConfigurer(new YamlSnakeYamlConfigurer());
            it.withBindFile(new File(getDataFolder(), "config.yml"));
            it.withRemoveOrphans(true);
            it.saveDefaults();
            it.load(true);
        });

        if (updateOldConfig()) saveAsync();

        BossItems items = new BossItems(this, this::settings);
        BossRewardService rewards = new BossRewardService(this, items);
        TitanModule titan = new TitanModule(this, this::settings, bosses, rewards, items);
        bosses.add(titan);
        bosses.add(new WardenModule(this, this::settings, bosses, rewards, items));
        ReaverModule reaver = new ReaverModule(this, this::settings, bosses, rewards, items);
        bosses.add(reaver);

        // MiniEvents turns each one on again if it was on before the restart.
        for (BossModule boss : bosses.all()) MiniEventsAPI.getPlugin().getModules().register(boss);

        getServer().getPluginManager().registerEvents(new BossListener(this, bosses), this);
        getServer().getPluginManager().registerEvents(reaver, this);
        // Items and loot spawners outlive the fight, so these listen even while the module is off.
        getServer().getPluginManager().registerEvents(new BossItemListener(this, this::settings, items, titan), this);
        getServer().getPluginManager().registerEvents(new TitanSpawnerListener(this, this::settings), this);
        getServer().getPluginManager().registerEvents(new TitanStandListener(this, this::settings, items), this);
        getServer().getPluginManager().registerEvents(new FrostLanternListener(this, this::settings), this);
        getServer().getPluginManager().registerEvents(new WhetstoneListener(this::settings, items), this);
        recipes = new BossRecipes(this, this::settings, items);
        recipes.register();
        getServer().getPluginManager().registerEvents(recipes, this);
        MiniEventsAPI.getPlugin().getAnnotationParser().parse(new BossCommand(this, bosses, items));

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new BossPlaceholders(this, TitanEvent.TYPE_ID, titan::activeFight).register();
            new BossPlaceholders(this, "bosses", bosses::activeFight).register();
        }
    }

    @Override
    public void onDisable() {
        for (BossModule boss : bosses.all()) boss.disable();
        if (recipes != null) recipes.unregister();
    }

    public @NotNull BossesConfig settings() {
        return settings;
    }

    /** Adds or updates values in a config.yml from an older version. @return true if it has to be saved */
    private boolean updateOldConfig() {
        boolean faster = settings.frostWarden.speedUpOldDefaults();
        boolean warden = settings.frostWarden.addMissingEntries();
        boolean reaver = settings.bloodReaver.addMissingEntries();
        return faster || warden || reaver;
    }

    /** Reads config.yml again. If it's broken, this throws and the old settings stay. */
    public void reloadBosses() {
        settings.load(true);
        if (updateOldConfig()) saveAsync();
        for (BossModule boss : bosses.all()) boss.reload();
        recipes.register();
    }

    /** Saves a spot as one of this boss's spawns. Moving a spawn within its world keeps its points and warp. */
    public synchronized void saveSpawn(@NotNull BossSettings boss, @NotNull String name, @NotNull Location location) {
        String key = name.toLowerCase(Locale.ROOT);
        Map<String, BossesConfig.SpawnPoint> spawns = copySpawns(boss);
        BossesConfig.SpawnPoint point = new BossesConfig.SpawnPoint(
                location.getWorld().getName(), location.getBlockX() + 0.5, location.getBlockY(), location.getBlockZ() + 0.5);
        BossesConfig.SpawnPoint old = spawns.get(key);
        if (old != null && old.world.equals(point.world)) point.copyExtrasFrom(old);
        spawns.put(key, point);
        boss.setSpawns(spawns);
        saveAsync();
    }

    /** Changes one spawn and saves. @return false if there's no spawn with that name. */
    public synchronized boolean editSpawn(@NotNull BossSettings boss, @NotNull String name,
                                          @NotNull Consumer<BossesConfig.SpawnPoint> edit) {
        BossesConfig.SpawnPoint point = copySpawns(boss).get(name.toLowerCase(Locale.ROOT));
        if (point == null) return false;
        point.copyExtrasFrom(point); // fresh lists, so a running fight never sees a half-made change
        edit.accept(point);
        saveAsync();
        return true;
    }

    /** @return false if there was no spawn with that name. */
    public synchronized boolean deleteSpawn(@NotNull BossSettings boss, @NotNull String name) {
        Map<String, BossesConfig.SpawnPoint> spawns = copySpawns(boss);
        if (spawns.remove(name.toLowerCase(Locale.ROOT)) == null) return false;
        boss.setSpawns(spawns);
        saveAsync();
        return true;
    }

    private static @NotNull Map<String, BossesConfig.SpawnPoint> copySpawns(@NotNull BossSettings boss) {
        Map<String, BossesConfig.SpawnPoint> spawns = boss.spawns();
        return spawns == null ? new LinkedHashMap<>() : new LinkedHashMap<>(spawns);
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
