package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * The sidebar shown during a fight. One per fight. Implementations must be safe from any thread.
 */
public interface BossScoreboard {

    /** Shows it to players in this world and gives the normal one back to everyone else. Called every second. */
    void sync(@NotNull World world);

    /** Gives everyone their normal scoreboard back. Called when the fight ends. */
    void clear();

    /** Used when no scoreboard plugin is installed or the scoreboard is off. */
    BossScoreboard NONE = new BossScoreboard() {
        @Override public void sync(@NotNull World world) {}
        @Override public void clear() {}
    };

    /** A TAB scoreboard if TAB is installed and the scoreboard is on, else a no-op one. */
    static @NotNull BossScoreboard create(@NotNull Plugin plugin, @NotNull BossesConfig.Scoreboard settings) {
        if (!settings.enabled || !Bukkit.getPluginManager().isPluginEnabled("TAB")) return NONE;
        try {
            // Only touched once TAB is known to be there.
            return new TabBossScoreboard(plugin, settings);
        } catch (LinkageError ex) {
            plugin.getLogger().warning("This TAB version doesn't have the scoreboard API: " + ex);
            return NONE;
        }
    }
}
