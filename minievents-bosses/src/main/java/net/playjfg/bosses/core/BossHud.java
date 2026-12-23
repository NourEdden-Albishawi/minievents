package net.playjfg.bosses.core;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The boss bar of one body: one per player, so each can show that player's own damage and rank.
 */
final class BossHud {

    private final Plugin plugin;
    private final BossSettings config;
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private volatile BossBar.Color color;
    /** Who has to get new text. Null when nothing is waiting. */
    private final AtomicReference<List<Player>> waiting = new AtomicReference<>();
    private volatile boolean closed;

    BossHud(@NotNull Plugin plugin, @NotNull BossSettings config, @NotNull BossBar.Color color) {
        this.plugin = plugin;
        this.color = color;
        this.config = config;
    }

    /**
     * Refreshes text for everyone in range and shows or hides bars. Boss thread only, but that only looks up who is
     * near: everyone has their own text, so writing it for a crowd is done on another thread.
     */
    void update(@NotNull BossFight fight, @NotNull BossBody body, @NotNull Location bossAt) {
        if (closed || !plugin.isEnabled()) return;
        int radius = config.boss().barRadius;
        List<Player> nearby = radius <= 0 ? List.of() : List.copyOf(bossAt.getNearbyPlayers(radius));
        // If the last one hasn't started yet, it simply uses this newer list.
        if (waiting.getAndSet(nearby) == null) Bukkit.getAsyncScheduler().runNow(plugin, t -> refresh(fight, body));
    }

    private synchronized void refresh(@NotNull BossFight fight, @NotNull BossBody body) {
        List<Player> players = waiting.getAndSet(null);
        if (players == null) return;
        Set<UUID> nearby = new HashSet<>();
        for (Player player : players) {
            if (closed) break;
            UUID id = player.getUniqueId();
            nearby.add(id);
            Component text = MessageService.parse(config.hud().bar, fight.tags(id, body));
            BossBar bar = bars.get(id);
            if (bar == null) {
                BossBar added = BossBar.bossBar(text, body.progress(), color, BossBar.Overlay.NOTCHED_10);
                bars.put(id, added);
                onThreadOf(player, () -> {
                    if (bars.get(id) != added) return; // the fight ended meanwhile
                    synchronized (added) {
                        player.showBossBar(added);
                    }
                });
            } else {
                synchronized (bar) {
                    bar.name(text);
                    bar.progress(body.progress());
                    bar.color(color);
                }
            }
        }
        for (UUID id : bars.keySet()) {
            if (!nearby.contains(id)) hide(id);
        }
        if (closed) hideEveryone(); // it ended while this was adding someone
    }

    /** Right after a hit, so the bar drops at once instead of on the next second. */
    void setProgress(float progress) {
        for (BossBar bar : bars.values()) {
            synchronized (bar) {
                bar.progress(progress);
            }
        }
    }

    void setColor(@NotNull BossBar.Color color) {
        this.color = color;
        for (BossBar bar : bars.values()) {
            synchronized (bar) {
                bar.color(color);
            }
        }
    }

    /** For good: nobody gets a bar from this one again. */
    void hideAll() {
        closed = true;
        hideEveryone();
    }

    private void hideEveryone() {
        for (UUID id : bars.keySet()) hide(id);
    }

    private void hide(@NotNull UUID id) {
        BossBar bar = bars.remove(id);
        Player player = bar == null ? null : Bukkit.getPlayer(id);
        if (player == null) return;
        onThreadOf(player, () -> {
            synchronized (bar) {
                player.hideBossBar(bar);
            }
        });
    }

    private void onThreadOf(@NotNull Player player, @NotNull Runnable change) {
        if (!plugin.isEnabled()) change.run(); // the server is stopping, nothing can be scheduled anymore
        else player.getScheduler().run(plugin, t -> change.run(), null);
    }
}
