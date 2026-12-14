package net.playjfg.koth.reward;

import net.playjfg.koth.config.KothConfig;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Supplier;

/**
 * Pays the winners by running the reward commands from config.yml.
 */
public final class RewardService {

    private final Plugin plugin;
    private final Supplier<KothConfig> config;

    public RewardService(@NotNull Plugin plugin, @NotNull Supplier<KothConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    /**
     * Gives each place its rewards.
     *
     * @param winners player names, best first (1st, 2nd, 3rd). Can be shorter than 3.
     */
    public void give(@NotNull List<String> winners) {
        if (winners.isEmpty()) return;
        List<List<String>> rewards = config.get().rewards();

        // Console commands must run on the global thread (this also works on Folia).
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            for (int place = 0; place < winners.size() && place < rewards.size(); place++) {
                String name = winners.get(place);
                for (String command : rewards.get(place)) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", name));
                }
            }
        });
    }
}
