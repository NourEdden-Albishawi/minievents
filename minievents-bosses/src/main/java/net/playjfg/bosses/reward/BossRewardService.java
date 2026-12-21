package net.playjfg.bosses.reward;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Pays the top damage dealers: runs the reward commands from config.yml and rolls the Titan Anchor.
 */
public final class BossRewardService {

    /** One player on the final leaderboard. */
    public record Ranked(@NotNull UUID id, @NotNull String name, double damage) {}

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final TitanAnchorItem anchor;

    public BossRewardService(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull TitanAnchorItem anchor) {
        this.plugin = plugin;
        this.config = config;
        this.anchor = anchor;
    }

    /** @param top best first. Can be shorter than 3. */
    public void give(@NotNull List<Ranked> top) {
        if (top.isEmpty()) return;
        BossesConfig.Titan titan = config.get().titan;

        // Console commands must run on the global thread (this also works on Folia).
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            for (int place = 0; place < Math.min(3, top.size()); place++) {
                Ranked ranked = top.get(place);
                for (String command : titan.rewards.forPlace(place)) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command
                            .replace("%player%", ranked.name())
                            .replace("%damage%", String.valueOf(Math.round(ranked.damage()))));
                }
            }
        });

        for (int place = 0; place < Math.min(3, top.size()); place++) {
            Ranked ranked = top.get(place);
            if (ThreadLocalRandom.current().nextDouble() >= titan.rewards.anchorChanceFor(place)) continue;
            Player player = Bukkit.getPlayer(ranked.id());
            if (player == null) continue; // left before the boss died
            anchor.give(player, 1);
            for (String line : titan.messages.anchorReceived) MessageService.send(player, line);
        }
    }
}
