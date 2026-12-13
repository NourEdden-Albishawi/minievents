package net.playjfg.koth.game;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.reward.RewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.event.EventState;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * One running KOTH game.
 *
 * Rules:
 * - The holder is whoever has been inside the zone the longest right now.
 *   They keep it until they leave or die, then the next one in line gets it.
 * - Only the holder's time goes up. Each player's time is kept, so it carries on if they come back.
 * - Everyone who steps in counts as a participant, even with 0 seconds.
 * - First to capture-seconds wins right away. Otherwise the top 3 by time win when time runs out.
 *
 * MiniEvents calls onTick once a second on the zone's own thread, so nothing here needs locks.
 */
public final class KothEvent implements MiniEvent {

    public static final String TYPE_ID = "koth";

    private final UUID instanceId = UUID.randomUUID();
    private final KothConfig config;
    private final RewardService rewards;
    private final Location center;
    private final BoundingBox box;

    private volatile EventState state = EventState.IDLE;

    /** Everyone who entered this game, in the order they first came in. */
    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    /** Players inside the zone right now, in the order they walked in. The first one is the holder. */
    private final LinkedHashSet<UUID> inside = new LinkedHashSet<>();
    /** Players who can currently see the boss bar. */
    private final Set<UUID> barViewers = new HashSet<>();

    private final BossBar bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private String lastBarText = "";
    private @Nullable UUID holder;
    private int secondsPassed;

    // Copies for placeholders. Other plugins may read them from any thread, so they are simple volatile text.
    private volatile String shownHolder = "-";
    private volatile String shownTime = "0:00";
    private volatile String shownLeft = "";

    public KothEvent(@NotNull KothConfig config, @NotNull World world, @NotNull RewardService rewards) {
        this.config = config;
        this.rewards = rewards;
        this.box = config.box().clone();
        this.center = box.getCenter().toLocation(world);
    }

    // ---- MiniEvent basics ----

    @Override public @NotNull UUID getInstanceId() { return instanceId; }
    @Override public @NotNull String getTypeId() { return TYPE_ID; }
    @Override public @NotNull String getDisplayName() { return "King of the Hill"; }
    @Override public @NotNull EventState getState() { return state; }
    @Override public void setState(@NotNull EventState state) { this.state = state; }
    @Override public @NotNull Location getAnchorLocation() { return center; }
    @Override public @NotNull BoundingBox getBoundingBox() { return box; }
    @Override public long getTickInterval() { return 20L; } // once a second

    /** Shown through %minievents_...% placeholders. */
    @Override
    public @Nullable String getPlaceholder(@NotNull String key) {
        return switch (key) {
            case "holder" -> shownHolder;
            case "time" -> shownTime;
            case "left" -> shownLeft;
            default -> null;
        };
    }

    // ---- Game loop ----

    @Override
    public void onStart(@NotNull EventContext context) {
        MessageService.broadcast(config.messages().start(), hillTag());
    }

    @Override
    public void onTick(long elapsedTicks) {
        secondsPassed++;

        updateInside();
        updateHolder();

        // Only the holder earns time.
        if (holder != null) {
            Participant current = participants.get(holder);
            current.seconds++;
            if (current.seconds >= config.captureSeconds()) {
                MessageService.broadcast(config.messages().captured(), playerTag(current.name));
                stop(EndReason.COMPLETED);
                return;
            }
        }

        if (secondsPassed >= config.maxSeconds()) {
            MessageService.broadcast(config.messages().timeout());
            stop(EndReason.TIMEOUT);
            return;
        }

        updatePlaceholders();
        updateBar();
    }

    private void updatePlaceholders() {
        Participant current = holder == null ? null : participants.get(holder);
        shownHolder = current == null ? "-" : current.name;
        shownTime = current == null ? "0:00" : formatTime(current.seconds);
        shownLeft = formatTime(config.maxSeconds() - secondsPassed);
    }

    @Override
    public void onEnd(@NotNull EndReason reason) {
        hideBarFromEveryone();

        // A cancelled game or a server shutdown gives no rewards.
        if (reason == EndReason.COMPLETED || reason == EndReason.TIMEOUT) {
            announceWinners();
        }

        participants.clear();
        inside.clear();
        holder = null;
    }

    // ---- Steps of a tick ----

    /** Finds who is in the zone. Only looks near the zone, never at the whole server. */
    private void updateInside() {
        Set<UUID> nowInside = new HashSet<>();
        double halfX = box.getWidthX() / 2, halfY = box.getHeight() / 2, halfZ = box.getWidthZ() / 2;

        for (Player player : center.getWorld().getNearbyPlayers(center, halfX, halfY, halfZ)) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) continue;
            if (!box.contains(player.getLocation().toVector())) continue;

            UUID id = player.getUniqueId();
            nowInside.add(id);
            // First time in? Log them as a participant with 0 seconds.
            participants.computeIfAbsent(id, key -> new Participant(player.getName(), participants.size()));
        }

        // Drop who left (or died), then add newcomers at the back of the line.
        inside.retainAll(nowInside);
        inside.addAll(nowInside);
    }

    /** The holder is the first one in line. Tells the server when it changes. */
    private void updateHolder() {
        UUID next = inside.isEmpty() ? null : inside.getFirst();
        if (Objects.equals(next, holder)) return;

        holder = next;
        if (holder != null) {
            MessageService.broadcast(config.messages().newHolder(), playerTag(participants.get(holder).name));
        }
    }

    /** Shows the boss bar to nearby players. Only sends updates when something actually changed. */
    private void updateBar() {
        String text = holder == null
                ? config.messages().barEmpty()
                : config.messages().bar()
                        .replace("<player>", participants.get(holder).name)
                        .replace("<time>", formatTime(participants.get(holder).seconds));
        text = text.replace("<left>", formatTime(config.maxSeconds() - secondsPassed));

        if (!text.equals(lastBarText)) {
            lastBarText = text;
            bar.name(MessageService.parse(text, hillTag()));
            float progress = holder == null ? 0f : (float) participants.get(holder).seconds / config.captureSeconds();
            bar.progress(Math.min(1f, progress));
        }

        // Who should see it: players near the zone.
        Set<UUID> nearby = new HashSet<>();
        if (config.barRadius() > 0) {
            for (Player player : center.getWorld().getNearbyPlayers(center, config.barRadius())) {
                nearby.add(player.getUniqueId());
                if (barViewers.add(player.getUniqueId())) player.showBossBar(bar);
            }
        }

        // Hide it from players who walked away.
        barViewers.removeIf(id -> {
            if (nearby.contains(id)) return false;
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.hideBossBar(bar);
            return true;
        });
    }

    // ---- Ending ----

    private void stop(@NotNull EndReason reason) {
        MiniEventsAPI.getManager().stopEvent(instanceId, reason);
    }

    /** Ranks everyone by time (ties go to whoever came in first) and pays the top 3. */
    private void announceWinners() {
        if (participants.isEmpty()) {
            MessageService.broadcast(config.messages().noWinners());
            return;
        }

        List<Participant> ranked = new ArrayList<>(participants.values());
        ranked.sort(Comparator.comparingInt((Participant p) -> p.seconds).reversed()
                .thenComparingInt(p -> p.joinOrder));

        List<String> top = new ArrayList<>(3);
        for (int i = 0; i < Math.min(3, ranked.size()); i++) {
            Participant p = ranked.get(i);
            top.add(p.name);
            MessageService.broadcast(config.messages().winnerLine(),
                    playerTag(p.name),
                    Placeholder.unparsed("place", String.valueOf(i + 1)),
                    Placeholder.unparsed("time", formatTime(p.seconds)));
        }
        rewards.give(top);
    }

    private void hideBarFromEveryone() {
        for (UUID id : barViewers) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.hideBossBar(bar);
        }
        barViewers.clear();
    }

    // ---- Small helpers ----

    private @NotNull TagResolver hillTag() {
        return Placeholder.parsed("hill", config.zoneName());
    }

    /** Player names are unparsed, so a name can never inject formatting. */
    private @NotNull TagResolver playerTag(@NotNull String name) {
        return TagResolver.resolver(hillTag(), Placeholder.unparsed("player", name));
    }

    /** 125 -> "2:05" */
    private static @NotNull String formatTime(int seconds) {
        seconds = Math.max(0, seconds);
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }

    /** One player's record in this game. */
    private static final class Participant {
        final String name;
        final int joinOrder;
        int seconds;

        Participant(String name, int joinOrder) {
            this.name = name;
            this.joinOrder = joinOrder;
        }
    }
}
