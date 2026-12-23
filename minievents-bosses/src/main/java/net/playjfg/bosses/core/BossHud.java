package net.playjfg.bosses.core;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One boss bar per player, so each one can show that player's own damage and rank.
 */
final class BossHud {

    private final BossSettings config;
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private volatile BossBar.Color color;

    BossHud(@NotNull BossSettings config, @NotNull BossBar.Color color) {
        this.color = color;
        this.config = config;
    }

    /** Refreshes text for everyone in range and shows or hides bars. Boss thread only. */
    void update(@NotNull BossFight fight, @NotNull Location bossAt) {
        float progress = fight.progress();
        Set<UUID> nearby = new HashSet<>();
        int radius = config.boss().barRadius;
        if (radius > 0) {
            for (Player player : bossAt.getNearbyPlayers(radius)) {
                UUID id = player.getUniqueId();
                nearby.add(id);
                Component text = MessageService.parse(config.hud().bar, fight.tags(id));
                BossBar bar = bars.get(id);
                if (bar == null) {
                    bar = BossBar.bossBar(text, progress, color, BossBar.Overlay.NOTCHED_10);
                    bars.put(id, bar);
                    player.showBossBar(bar);
                } else {
                    bar.name(text);
                    bar.progress(progress);
                    bar.color(color);
                }
            }
        }
        bars.entrySet().removeIf(entry -> {
            if (nearby.contains(entry.getKey())) return false;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) player.hideBossBar(entry.getValue());
            return true;
        });
    }

    /** Right after a hit, so the bar drops at once instead of on the next second. */
    void setProgress(float progress) {
        for (BossBar bar : bars.values()) bar.progress(progress);
    }

    void setColor(@NotNull BossBar.Color color) {
        this.color = color;
        for (BossBar bar : bars.values()) bar.color(color);
    }

    void hideAll() {
        for (Map.Entry<UUID, BossBar> entry : bars.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) player.hideBossBar(entry.getValue());
        }
        bars.clear();
    }
}
