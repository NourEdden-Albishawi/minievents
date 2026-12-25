package net.playjfg.bosses;

import net.playjfg.bosses.beastmaster.BeastmasterModule;
import net.playjfg.bosses.command.BossCommand;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.ConfigFiles;
import net.playjfg.bosses.item.BeastWhistleListener;
import net.playjfg.bosses.item.BossItemMenu;
import net.playjfg.bosses.item.BossItemListener;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.OldItemsListener;
import net.playjfg.bosses.item.HuntersCharmListener;
import net.playjfg.bosses.item.BossRecipes;
import net.playjfg.bosses.item.ShardsReactorListener;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.item.FrostLanternListener;
import net.playjfg.bosses.item.WhetstoneListener;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.core.BossListener;
import net.playjfg.bosses.core.ModelHitListener;
import net.playjfg.bosses.core.BossModule;
import net.playjfg.bosses.core.BossPlaceholders;
import net.playjfg.bosses.core.BossRegistry;
import net.playjfg.bosses.core.PlaceholderValues;
import net.playjfg.bosses.stats.BossStats;
import net.playjfg.bosses.item.SummoningMenu;
import org.bukkit.entity.Player;
import java.util.concurrent.TimeUnit;
import net.playjfg.bosses.core.BossSettings;
import net.playjfg.bosses.core.model.BossModel;
import net.playjfg.bosses.pack.ResourcePackListener;
import net.playjfg.bosses.reaver.ReaverModule;
import net.playjfg.bosses.titan.TitanModule;
import net.playjfg.bosses.titan.TitanSpawnerListener;
import net.playjfg.bosses.warden.WardenModule;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Loads the config files and adds each boss to /minievent modules.
 * A boss only runs while its module is turned on.
 */
public final class BossesPlugin extends JavaPlugin {

    private ConfigFiles files;
    private volatile BossesConfig settings;
    /** Bosses with changes that aren't in their file yet. */
    private final Set<BossModule> unsaved = ConcurrentHashMap.newKeySet();
    private final ResourcePackListener pack = new ResourcePackListener(this, this::settings);
    private final BossRegistry bosses = new BossRegistry(this::settings, pack::seesModels, pack::hasPack);
    private BossItems items;
    private BossRecipes recipes;
    private BeastWhistleListener whistles;
    private BossStats stats;

    @Override
    public void onEnable() {
        files = new ConfigFiles(getDataPath(), getLogger());
        try {
            settings = files.load();
        } catch (IOException ex) {
            throw new UncheckedIOException("A config file is broken: " + ex.getMessage(), ex);
        }
        // Read ahead of time, so the first fight doesn't have to wait for the files.
        Bukkit.getAsyncScheduler().runNow(this, t -> BossModel.preload(this));

        items = new BossItems(this, this::settings);
        BossRewardService rewards = new BossRewardService(this);
        TitanModule titan = new TitanModule(this, this::settings, bosses, rewards, items);
        bosses.add(titan);
        bosses.add(new WardenModule(this, this::settings, bosses, rewards, items));
        ReaverModule reaver = new ReaverModule(this, this::settings, bosses, rewards, items);
        bosses.add(reaver);
        bosses.add(new BeastmasterModule(this, this::settings, bosses, rewards, items));

        stats = new BossStats(settings.database, bosses.ids(), getDataPath(), getLogger(), background(), BossStats::isOnline);
        bosses.logFights(stats::fightEnded);
        getServer().getPluginManager().registerEvents(stats, this);
        stats.start(Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList());

        // MiniEvents turns each one on again if it was on before the restart.
        for (BossModule boss : bosses.all()) MiniEventsAPI.getPlugin().getModules().register(boss);

        getServer().getPluginManager().registerEvents(new BossListener(this, bosses), this);
        getServer().getPluginManager().registerEvents(new ModelHitListener(bosses), this);
        getServer().getPluginManager().registerEvents(reaver, this);
        // Items and loot spawners outlive the fight, so these listen even while the module is off.
        getServer().getPluginManager().registerEvents(new BossItemListener(this, this::settings, items), this);
        getServer().getPluginManager().registerEvents(new SummoningMenu(this, this::settings, bosses, stats), this);
        getServer().getPluginManager().registerEvents(new TitanSpawnerListener(this, this::settings), this);
        ShardsReactorListener reactors = new ShardsReactorListener(this, this::settings, items, pack::seesModels);
        getServer().getPluginManager().registerEvents(reactors, this);
        getServer().getPluginManager().registerEvents(reactors.menu(), this);
        getServer().getPluginManager().registerEvents(new OldItemsListener(items), this);
        BossItemMenu itemMenu = new BossItemMenu(this::settings, items);
        getServer().getPluginManager().registerEvents(itemMenu, this);
        getServer().getPluginManager().registerEvents(new FrostLanternListener(this, this::settings), this);
        getServer().getPluginManager().registerEvents(new WhetstoneListener(this::settings, items), this);
        getServer().getPluginManager().registerEvents(new HuntersCharmListener(this::settings), this);
        whistles = new BeastWhistleListener(this, this::settings);
        getServer().getPluginManager().registerEvents(whistles, this);
        recipes = new BossRecipes(this, this::settings, items);
        recipes.register();
        getServer().getPluginManager().registerEvents(recipes, this);

        getServer().getPluginManager().registerEvents(pack, this);
        MiniEventsAPI.getPlugin().getAnnotationParser().parse(new BossCommand(this, bosses, items, itemMenu, pack));

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            PlaceholderValues values = new PlaceholderValues(this::settings, bosses, stats, pack::seesModels);
            new BossPlaceholders(this, "bosses", values, null).register();
            for (BossModule boss : bosses.all()) {
                if (!boss.id().contains("_")) new BossPlaceholders(this, boss.id(), values, boss).register();
            }
        }
    }

    private @NotNull BossStats.Background background() {
        return new BossStats.Background() {
            @Override
            public void run(@NotNull Runnable task) {
                if (isEnabled()) Bukkit.getAsyncScheduler().runNow(BossesPlugin.this, t -> task.run());
            }

            @Override
            public void later(@NotNull Runnable task, int seconds) {
                if (isEnabled()) Bukkit.getAsyncScheduler().runDelayed(BossesPlugin.this, t -> task.run(), seconds, TimeUnit.SECONDS);
            }
        };
    }

    @Override
    public void onDisable() {
        for (BossModule boss : bosses.all()) boss.disable();
        if (recipes != null) recipes.unregister();
        if (whistles != null) whistles.removeAll();
        saveNow(); // async tasks don't run anymore
        if (stats != null) stats.stop();
    }

    public @NotNull BossesConfig settings() {
        return settings;
    }

    /**
     * One of our items by its jfg:item_id, or null if it isn't ours. JFGTools calls this by name to show the hearts in its
     * upgrade menu, so it has to stay public and keep this name.
     */
    public @Nullable ItemStack customItem(@NotNull String id) {
        BossItemType type = BossItemType.fromId(id);
        return type == null || items == null ? null : items.create(type);
    }

    /**
     * Reads all config files again without holding up the server. If one is broken, the old settings stay.
     *
     * @param done runs on the global thread when it's finished, with what went wrong or null
     */
    public void reloadBosses(@NotNull Consumer<@Nullable Exception> done) {
        Bukkit.getAsyncScheduler().runNow(this, task -> {
            Exception error = null;
            try {
                readAgain();
            } catch (Exception ex) {
                error = ex;
            }
            Exception result = error;
            Bukkit.getGlobalRegionScheduler().execute(this, () -> {
                if (result == null) {
                    for (BossModule boss : bosses.all()) boss.reload();
                    recipes.register();
                }
                done.accept(result);
            });
        });
    }

    private synchronized void readAgain() throws IOException {
        saveNow(); // or a spawn set a moment ago would be lost
        settings = files.load();
    }

    /** Saves a spot as one of this boss's spawns. Moving a spawn within its world keeps its points and warp. */
    public synchronized void saveSpawn(@NotNull BossModule boss, @NotNull String name, @NotNull Location location) {
        String key = name.toLowerCase(Locale.ROOT);
        Map<String, BossesConfig.SpawnPoint> spawns = copySpawns(boss.settings());
        BossesConfig.SpawnPoint point = new BossesConfig.SpawnPoint(
                location.getWorld().getName(), location.getBlockX() + 0.5, location.getBlockY(), location.getBlockZ() + 0.5);
        BossesConfig.SpawnPoint old = spawns.get(key);
        if (old != null && old.world.equals(point.world)) point.copyExtrasFrom(old);
        spawns.put(key, point);
        boss.settings().setSpawns(spawns);
        saveAsync(boss);
    }

    /** Changes one spawn and saves. @return false if there's no spawn with that name. */
    public synchronized boolean editSpawn(@NotNull BossModule boss, @NotNull String name,
                                          @NotNull Consumer<BossesConfig.SpawnPoint> edit) {
        BossesConfig.SpawnPoint point = copySpawns(boss.settings()).get(name.toLowerCase(Locale.ROOT));
        if (point == null) return false;
        point.copyExtrasFrom(point); // fresh lists, so a running fight never sees a half-made change
        edit.accept(point);
        saveAsync(boss);
        return true;
    }

    /** @return false if there was no spawn with that name. */
    public synchronized boolean deleteSpawn(@NotNull BossModule boss, @NotNull String name) {
        Map<String, BossesConfig.SpawnPoint> spawns = copySpawns(boss.settings());
        if (spawns.remove(name.toLowerCase(Locale.ROOT)) == null) return false;
        boss.settings().setSpawns(spawns);
        saveAsync(boss);
        return true;
    }

    private static @NotNull Map<String, BossesConfig.SpawnPoint> copySpawns(@NotNull BossSettings boss) {
        Map<String, BossesConfig.SpawnPoint> spawns = boss.spawns();
        return spawns == null ? new LinkedHashMap<>() : new LinkedHashMap<>(spawns);
    }

    /** Saves this boss's file soon, on another thread. */
    private void saveAsync(@NotNull BossModule boss) {
        unsaved.add(boss);
        Bukkit.getAsyncScheduler().runNow(this, task -> saveNow());
    }

    private synchronized void saveNow() {
        for (BossModule boss : bosses.all()) {
            if (!unsaved.remove(boss)) continue;
            try {
                ((OkaeriConfig) boss.settings()).save();
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Could not save the config file of " + boss.name(), ex);
            }
        }
    }
}
