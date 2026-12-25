package net.playjfg.bosses.core;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * The boss bar of one body: one per player, so each can show that player's own damage and rank.
 */
final class BossHud {

    /** A bar is 182 pixels long, so nobody can see a smaller change than this. */
    private static final float VISIBLE_CHANGE = 0.0025f;
    /** Stand for a player's own numbers in a text that's still the same for everyone. Nobody can type these. */
    private static final String DAMAGE = "\uE0D1", RANK = "\uE0D2";
    /** These color a text letter by letter, so they have to know all of it. */
    private static final Pattern LETTER_BY_LETTER = Pattern.compile("<(gradient|transition|rainbow|pride)", Pattern.CASE_INSENSITIVE);

    private final Plugin plugin;
    private final BossSettings config;
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private volatile BossBar.Color color;
    /** Who has to get new text. Null when nothing is waiting. */
    private final AtomicReference<List<Player>> waiting = new AtomicReference<>();
    private volatile boolean closed;
    /** What the bars show. Only for the boss's thread. */
    private float shown = 1;
    private final boolean everyoneAlone;

    BossHud(@NotNull Plugin plugin, @NotNull BossSettings config, @NotNull BossBar.Color color) {
        this.plugin = plugin;
        this.color = color;
        this.config = config;
        this.everyoneAlone = LETTER_BY_LETTER.matcher(config.hud().bar).find();
    }

    /**
     * Refreshes text for everyone in range and shows or hides bars. Boss thread only, but that only looks up who is
     * near: everyone has their own text, so writing it for a crowd is done on another thread.
     */
    void update(@NotNull BossFight fight, @NotNull BossBody body, @NotNull Location bossAt) {
        if (closed || !plugin.isEnabled()) return;
        int radius = config.boss().barRadius;
        List<Player> nearby = radius <= 0 ? List.of() : List.copyOf(fight.playersNear(bossAt, radius));
        // If the last one hasn't started yet, it simply uses this newer list.
        if (waiting.getAndSet(nearby) == null) Bukkit.getAsyncScheduler().runNow(plugin, t -> refresh(fight, body));
    }

    private synchronized void refresh(@NotNull BossFight fight, @NotNull BossBody body) {
        List<Player> players = waiting.getAndSet(null);
        if (players == null) return;
        Set<UUID> nearby = HashSet.newHashSet(players.size());
        // Only damage and rank differ. So the text is made once, and everyone's own numbers are put in after that.
        TagResolver shared = fight.tags(null, body);
        Component template = everyoneAlone ? null : MessageService.parse(config.hud().bar, shared, fight.playerTags(DAMAGE, RANK));
        Map<String, Component> texts = new HashMap<>();
        for (Player player : players) {
            if (closed) break;
            UUID id = player.getUniqueId();
            nearby.add(id);
            String damage = String.valueOf(fight.placeholder("damage", id)), rank = String.valueOf(fight.placeholder("rank", id));
            Component text = texts.computeIfAbsent(damage + '|' + rank, key -> template != null ? fill(template, damage, rank)
                    : MessageService.parse(config.hud().bar, shared, fight.playerTags(damage, rank)));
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

    /** Puts a player's numbers into the text. */
    static @NotNull Component fill(@NotNull Component text, @NotNull String damage, @NotNull String rank) {
        Component filled = text;
        if (text instanceof TextComponent words) {
            String before = words.content(), after = before.replace(DAMAGE, damage).replace(RANK, rank);
            if (!after.equals(before)) filled = words.content(after);
        }
        List<Component> children = text.children();
        if (children.isEmpty()) return filled;
        List<Component> changed = new ArrayList<>(children.size());
        for (Component child : children) changed.add(fill(child, damage, rank));
        return filled.children(changed);
    }

    /** Every few ticks, so the bar drops soon after a hit and not only on the next second. Boss's thread. */
    void showHealth(@NotNull BossBody body) {
        float now = body.progress();
        if (Math.abs(now - shown) < VISIBLE_CHANGE || closed || !plugin.isEnabled()) return;
        shown = now;
        // For everyone, so not on the boss's thread.
        Bukkit.getAsyncScheduler().runNow(plugin, t -> {
            for (BossBar bar : bars.values()) {
                synchronized (bar) {
                    bar.progress(body.progress());
                }
            }
        });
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
