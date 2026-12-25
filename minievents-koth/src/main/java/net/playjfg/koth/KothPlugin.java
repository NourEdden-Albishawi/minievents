package net.playjfg.koth;

import net.playjfg.koth.command.KothCommand;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.item.BountyBoostService;
import net.playjfg.koth.item.KothItemApplyListener;
import net.playjfg.koth.item.KothItemListener;
import net.playjfg.koth.item.KothItemType;
import net.playjfg.koth.item.KothItems;
import net.playjfg.koth.item.KothRecipes;
import net.playjfg.koth.item.KothSummonerMenu;
import net.playjfg.koth.reward.RewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.libs.okaeri.configs.ConfigManager;
import net.playjfg.minievents.libs.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.logging.Level;

/**
 * Starts KOTH: loads the config, adds the module to MiniEvents, registers /koth and the custom items.
 * The game itself only runs while the module is turned on in /minievent modules.
 */
public final class KothPlugin extends JavaPlugin {

    private KothConfig settings;
    private KothModule module;
    private KothItems items;
    private KothRecipes recipes;
    private BountyBoostService bounty;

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

        // Items work even while the KOTH module is off; only the Summoner needs it on.
        items = new KothItems(this, this::settings);
        recipes = new KothRecipes(this, this::settings, items);
        bounty = new BountyBoostService(this, this::settings);
        KothSummonerMenu summonerMenu = new KothSummonerMenu(this, this::settings, module);
        recipes.register();

        PluginManager plugins = getServer().getPluginManager();
        plugins.registerEvents(recipes, this);
        plugins.registerEvents(bounty, this);
        plugins.registerEvents(summonerMenu, this);
        plugins.registerEvents(new KothItemListener(this::settings, items, summonerMenu, bounty), this);
        plugins.registerEvents(new KothItemApplyListener(this::settings, items), this);

        MiniEventsAPI.getPlugin().getAnnotationParser().parse(new KothCommand(this, module, items));
    }

    @Override
    public void onDisable() {
        if (module != null) module.disable();
        if (bounty != null) bounty.shutdown();
        if (recipes != null) recipes.unregister();
    }

    public @NotNull KothConfig settings() {
        return settings;
    }

    /**
     * One of our items by its jfg:item_id, or null if it isn't ours. JFGTools calls this by name to show the KoTH Anchor in
     * its upgrade menu, so it has to stay public and keep this name.
     */
    public @Nullable ItemStack customItem(@NotNull String id) {
        KothItemType type = KothItemType.fromId(id);
        return type == null || items == null ? null : items.create(type);
    }

    /** Reads config.yml again. If it's broken, this throws and the old settings stay. */
    public void reloadKoth() {
        settings.load(true);
        module.reload();
        // Recipe changes go through the global thread on Folia.
        Bukkit.getGlobalRegionScheduler().execute(this, recipes::register);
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
