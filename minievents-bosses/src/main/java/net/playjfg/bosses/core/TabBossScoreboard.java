package net.playjfg.bosses.core;

import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import me.neznamy.tab.api.scoreboard.Scoreboard;
import me.neznamy.tab.api.scoreboard.ScoreboardManager;
import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A boss scoreboard through the TAB plugin's API. Showing it this way overrides TAB's own scoreboards
 * (and their display conditions) for that player only; resetting it gives TAB's normal one back.
 * Only this class touches TAB classes, so the plugin still loads without TAB.
 */
final class TabBossScoreboard implements BossScoreboard {

    private static final String NAME = "minievents_boss";

    private final Plugin plugin;
    private final BossesConfig.Scoreboard settings;
    private final AtomicBoolean waiting = new AtomicBoolean();

    // Only used while holding this object's lock.
    private @Nullable Scoreboard board;
    private boolean created;
    private boolean cleared;
    private final Set<UUID> shown = new HashSet<>();

    TabBossScoreboard(@NotNull Plugin plugin, @NotNull BossesConfig.Scoreboard settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    private @Nullable Scoreboard create() {
        Scoreboard made = null;
        try {
            ScoreboardManager manager = manager();
            if (manager != null) {
                if (manager.getRegisteredScoreboards().containsKey(NAME)) manager.removeScoreboard(NAME);
                made = manager.createScoreboard(NAME, settings.title, settings.lines);
            } else {
                plugin.getLogger().warning("TAB's scoreboard feature is off, so the boss scoreboard can't be shown.");
            }
        } catch (RuntimeException | LinkageError ex) { // the second one if this TAB is too different
            plugin.getLogger().warning("Couldn't create the boss scoreboard in TAB: " + ex);
        }
        return made;
    }

    /** Goes through everyone online, so not on the boss's thread. */
    @Override
    public void sync(@NotNull World world) {
        if (!plugin.isEnabled() || waiting.getAndSet(true)) return;
        Bukkit.getAsyncScheduler().runNow(plugin, t -> {
            waiting.set(false);
            syncNow(world);
        });
    }

    private synchronized void syncNow(@NotNull World world) {
        if (cleared) return;
        if (!created) {
            created = true;
            board = create();
        }
        Scoreboard scoreboard = board;
        ScoreboardManager manager = manager();
        if (scoreboard == null || manager == null) return;
        try {
            shown.removeIf(id -> Bukkit.getPlayer(id) == null); // left the server
            for (Player player : Bukkit.getOnlinePlayers()) {
                TabPlayer tab = TabAPI.getInstance().getPlayer(player.getUniqueId());
                if (tab == null || !tab.isLoaded()) continue;
                boolean inWorld = player.getWorld().equals(world);
                if (inWorld && shown.add(player.getUniqueId())) manager.showScoreboard(tab, scoreboard);
                else if (!inWorld && shown.remove(player.getUniqueId())) manager.resetScoreboard(tab);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Boss scoreboard update failed: " + ex);
        }
    }

    @Override
    public void clear() {
        if (plugin.isEnabled()) Bukkit.getAsyncScheduler().runNow(plugin, t -> clearNow());
        else clearNow();
    }

    private synchronized void clearNow() {
        cleared = true;
        ScoreboardManager manager = manager();
        if (manager == null) return;
        try {
            for (UUID id : shown) {
                TabPlayer tab = TabAPI.getInstance().getPlayer(id);
                if (tab != null && tab.isLoaded()) manager.resetScoreboard(tab);
            }
            shown.clear();
            if (board != null) manager.removeScoreboard(board);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Couldn't remove the boss scoreboard from TAB: " + ex);
        }
    }

    private static @Nullable ScoreboardManager manager() {
        try {
            return TabAPI.getInstance().getScoreboardManager();
        } catch (RuntimeException | LinkageError ex) {
            return null; // TAB is reloading or gone
        }
    }
}
