package net.playjfg.bosses.reward;

import net.playjfg.bosses.core.BossSettings;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Rewards the top 3 damage dealers by running the commands from the boss's config file, so other plugins such as
 * crates decide what they get. Works for every boss.
 */
public final class BossRewardService {

    /** One player on the final leaderboard. */
    public record Ranked(@NotNull UUID id, @NotNull String name, double damage) {}

    private final Plugin plugin;

    public BossRewardService(@NotNull Plugin plugin) {
        this.plugin = plugin;
    }

    /** @param top best first. Can be shorter than 3. */
    public void give(@NotNull BossSettings boss, @NotNull List<Ranked> top) {
        if (top.isEmpty()) return;

        // Console commands must run on the global thread (this also works on Folia).
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            for (int place = 0; place < Math.min(3, top.size()); place++) {
                Ranked ranked = top.get(place);
                for (String command : boss.rewards().forPlace(place)) {
                    run(command
                            .replace("%player%", ranked.name())
                            .replace("%damage%", String.valueOf(Math.round(ranked.damage()))));
                }
            }
        });
    }

    /** A command that fails must not cost the others their reward. */
    private void run(@NotNull String command) {
        try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) {
                plugin.getLogger().warning("Boss reward command doesn't exist: " + command);
            }
        } catch (CommandException ex) {
            plugin.getLogger().warning("Boss reward command failed: " + command + " (" + ex.getMessage() + ")");
        }
    }
}
