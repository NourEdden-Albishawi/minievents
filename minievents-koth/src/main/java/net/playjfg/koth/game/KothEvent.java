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
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class KothEvent implements MiniEvent {

    public static final String TYPE_ID = "koth";

    private final UUID instanceId = UUID.randomUUID();
    private final KothConfig config;
    private final KothConfig.Arena arena;
    private final RewardService rewards;
    private final Location center;
    private final BoundingBox box;
    private final KothZoneDisplay zoneDisplay;

    private volatile EventState state = EventState.IDLE;

    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> inside = new LinkedHashSet<>();
    private final Set<UUID> barViewers = new HashSet<>();

    private final BossBar bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private String lastBarText = "";
    private @Nullable UUID holder;
    private int secondsPassed;

    private volatile String shownHolder = "-";
    private volatile String shownTime = "0:00";
    private volatile String shownLeft = "";
    private volatile String shownHill;

    public KothEvent(
            @NotNull KothConfig config,
            @NotNull KothConfig.Arena arena,
            @NotNull World world,
            @NotNull RewardService rewards
    ) {
        this.config = config;
        this.arena = arena;
        this.rewards = rewards;
        this.box = arena.toBoundingBox();
        this.center = box.getCenter().toLocation(world);
        this.shownHill = arena.name;
        this.zoneDisplay = new KothZoneDisplay(MiniEventsAPI.getPlugin(), config, box, center, () -> holder != null);

    }

    // ---- MiniEvent basics ----

    @Override
    public @NotNull UUID getInstanceId() {
        return instanceId;
    }

    @Override
    public @NotNull String getTypeId() {
        return TYPE_ID;
    }

    @Override
    public @NotNull String getDisplayName() {
        return "King of the Hill";
    }

    @Override
    public @NotNull EventState getState() {
        return state;
    }

    @Override
    public void setState(@NotNull EventState state) {
        this.state = state;
    }

    @Override
    public @NotNull Location getAnchorLocation() {
        return center;
    }

    @Override
    public @NotNull BoundingBox getBoundingBox() {
        return box;
    }

    @Override
    public long getTickInterval() {
        return 20L;
    }

    @Override
    public @Nullable String getPlaceholder(@NotNull String key) {
        return switch (key) {
            case "holder" -> shownHolder;
            case "time" -> shownTime;
            case "left" -> shownLeft;
            case "hill" -> shownHill;
            default -> null;
        };
    }

    // ---- Game loop ----

    @Override
    public void onStart(@NotNull EventContext context) {
        broadcastLines(config.messages.start, hillTag());
        zoneDisplay.start();
    }

    @Override
    public void onTick(long elapsedTicks) {
        secondsPassed++;

        updateInside();
        updateHolder();

        int captureSeconds = Math.max(1, config.game.captureSeconds);
        int maxSeconds = config.game.maxSeconds();

        // Only the holder earns time.
        if (holder != null) {
            Participant current = participants.get(holder);
            current.currentSeconds++;
            if (current.currentSeconds > current.bestSeconds) {
                current.bestSeconds = current.currentSeconds;
            }
            if (current.currentSeconds >= captureSeconds) {
                broadcastLines(config.messages.captured, playerTag(current.name));
                stop(EndReason.COMPLETED);
                zoneDisplay.stop();
                return;
            }
        }


        if (secondsPassed >= maxSeconds) {
            broadcastLines(config.messages.timeout, hillTag());
            stop(EndReason.TIMEOUT);
            return;
        }

        updatePlaceholders();
        updateBar();
    }

    private void updatePlaceholders() {
        Participant current = holder == null ? null : participants.get(holder);
        shownHolder = current == null ? "-" : current.name;
        shownTime = current == null ? "0:00" : formatTime(current.currentSeconds);
        shownLeft = formatTime(config.game.maxSeconds() - secondsPassed);
    }


    @Override
    public void onEnd(@NotNull EndReason reason) {
        hideBarFromEveryone();

        if (reason == EndReason.COMPLETED || reason == EndReason.TIMEOUT) {
            announceWinners();
        }

        participants.clear();
        inside.clear();
        holder = null;
    }
    // ---- Steps of a tick ----

    private void updateInside() {
        Set<UUID> nowInside = new HashSet<>();
        double halfX = box.getWidthX() / 2, halfY = box.getHeight() / 2, halfZ = box.getWidthZ() / 2;

        for (Player player : center.getWorld().getNearbyPlayers(center, halfX, halfY, halfZ)) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) continue;
            if (!box.contains(player.getLocation().toVector())) continue;

            UUID id = player.getUniqueId();
            nowInside.add(id);
            participants.computeIfAbsent(id, key -> new Participant(player.getName(), participants.size()));
        }

        for (Map.Entry<UUID, Participant> entry : participants.entrySet()) {
            if (!nowInside.contains(entry.getKey())) {
                entry.getValue().currentSeconds = 0;
            }
        }

        inside.retainAll(nowInside);
        inside.addAll(nowInside);
    }

    private void updateHolder() {
        UUID next = inside.isEmpty() ? null : inside.getFirst();
        if (Objects.equals(next, holder)) return;

        holder = next;
        if (holder != null) {
            broadcastLines(config.messages.newHolder, playerTag(participants.get(holder).name));
        }
    }

    private void updateBar() {
        int captureSeconds = Math.max(1, config.game.captureSeconds);
        String text = holder == null
                ? config.messages.barEmpty
                : config.messages.bar
                .replace("<player>", participants.get(holder).name)
                .replace("<time>", formatTime(participants.get(holder).currentSeconds));
        text = text.replace("<left>", formatTime(config.game.maxSeconds() - secondsPassed));

        if (!text.equals(lastBarText)) {
            lastBarText = text;
            bar.name(MessageService.parse(text, hillTag()));
            float progress = holder == null ? 0f : (float) participants.get(holder).currentSeconds / captureSeconds;
            bar.progress(Math.min(1f, progress));
        }


        Set<UUID> nearby = new HashSet<>();
        int barRadius = config.game.barRadius;
        if (barRadius > 0) {
            for (Player player : center.getWorld().getNearbyPlayers(center, barRadius)) {
                nearby.add(player.getUniqueId());
                if (barViewers.add(player.getUniqueId())) player.showBossBar(bar);
            }
        }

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

    private void announceWinners() {
        if (participants.isEmpty()) {
            broadcastLines(config.messages.noWinners, hillTag());
            return;
        }

        List<Participant> ranked = new ArrayList<>(participants.values());
        ranked.sort(Comparator.comparingInt((Participant p) -> p.bestSeconds).reversed()
                .thenComparingInt(p -> p.joinOrder));

        List<String> top = new ArrayList<>(3);
        for (int i = 0; i < Math.min(3, ranked.size()); i++) {
            Participant p = ranked.get(i);
            top.add(p.name);
            MessageService.broadcast(config.messages.winnerLine,
                    playerTag(p.name),
                    Placeholder.unparsed("place", String.valueOf(i + 1)),
                    Placeholder.unparsed("time", formatTime(p.bestSeconds)));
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

    private void broadcastLines(@Nullable List<String> lines, @NotNull TagResolver... resolvers) {
        if (lines == null || lines.isEmpty()) return;
        for (String line : lines) {
            MessageService.broadcast(line, resolvers);
        }
    }

    private @NotNull TagResolver hillTag() {
        return Placeholder.parsed("hill", arena.name);
    }

    private @NotNull TagResolver playerTag(@NotNull String name) {
        return TagResolver.resolver(hillTag(), Placeholder.unparsed("player", name));
    }

    private static @NotNull String formatTime(int seconds) {
        seconds = Math.max(0, seconds);
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }

    /**
     * One player's record in this game.
     */
    private static final class Participant {
        final String name;
        final int joinOrder;
        int currentSeconds;
        int bestSeconds;

        Participant(String name, int joinOrder) {
            this.name = name;
            this.joinOrder = joinOrder;
        }
    }

}
