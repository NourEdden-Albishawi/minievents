package net.playjfg.bosses.reward;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossSettings;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pays the top damage dealers: runs the reward commands from the boss's config file and rolls the custom items
 * for each place. Works for every boss.
 */
public final class BossRewardService {

    /** One player on the final leaderboard. */
    public record Ranked(@NotNull UUID id, @NotNull String name, double damage) {}

    private final Plugin plugin;
    private final BossItems items;

    public BossRewardService(@NotNull Plugin plugin, @NotNull BossItems items) {
        this.plugin = plugin;
        this.items = items;
    }

    /** @param top best first. Can be shorter than 3. */
    public void give(@NotNull BossSettings boss, @NotNull List<Ranked> top) {
        if (top.isEmpty()) return;

        // Console commands must run on the global thread (this also works on Folia).
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            for (int place = 0; place < Math.min(3, top.size()); place++) {
                Ranked ranked = top.get(place);
                for (String command : boss.rewards().forPlace(place)) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command
                            .replace("%player%", ranked.name())
                            .replace("%damage%", String.valueOf(Math.round(ranked.damage()))));
                }
            }
        });

        BossesConfig.Rewards rewards = boss.rewards();
        for (int place = 0; place < Math.min(3, top.size()); place++) {
            Ranked ranked = top.get(place);
            Player player = Bukkit.getPlayer(ranked.id());
            if (player == null) continue; // left before the boss died

            for (Map.Entry<String, List<Double>> entry : rewards.itemChances.entrySet()) {
                BossItemType type = BossItemType.fromId(entry.getKey());
                if (type == null || !roll(entry.getValue(), place)) continue;
                ItemStack item = type.isTrophy()
                        ? items.createTrophy(type, ranked.name(), place + 1, String.valueOf(Math.round(ranked.damage())))
                        : items.create(type);
                give(boss, player, type, item);
            }
        }
    }

    private static boolean roll(@NotNull List<Double> chances, int place) {
        double chance = BossesConfig.Rewards.chance(chances, place);
        return chance > 0 && ThreadLocalRandom.current().nextDouble() < chance;
    }

    private void give(@NotNull BossSettings boss, @NotNull Player player, @NotNull BossItemType type, @NotNull ItemStack item) {
        items.give(player, item, 1);
        MessageService.send(player, boss.messages().itemReceived, Placeholder.component("item", items.name(type)));
    }
}
