package net.playjfg.koth;

import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.game.KothEvent;
import net.playjfg.koth.reward.RewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.module.EventModule;
import net.playjfg.minievents.api.schedule.EventScheduleDefinition;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * KOTH's on/off switch in /minievent modules.
 * While it's off, KOTH isn't registered anywhere and uses nothing.
 */
public final class KothModule implements EventModule {

    /** Why /koth start can fail, so the command can tell the admin. */
    public enum StartResult {
        STARTED,
        MODULE_OFF,
        ALREADY_RUNNING,
        NO_ARENAS,
        ARENA_NOT_FOUND,
        WORLD_MISSING
    }

    private final Supplier<KothConfig> config;
    private final RewardService rewards;
    private volatile boolean enabled;

    /** Holds the arena selected for the event currently being constructed. */
    private volatile @Nullable KothConfig.Arena pendingArena;

    public KothModule(@NotNull Supplier<KothConfig> config, @NotNull RewardService rewards) {
        this.config = config;
        this.rewards = rewards;
    }

    @Override public @NotNull String id() { return KothEvent.TYPE_ID; }
    @Override public @NotNull String displayName() { return "King of the Hill"; }
    @Override public @NotNull Material icon() { return Material.GOLDEN_HELMET; }

    @Override
    public @NotNull List<String> description() {
        return List.of("Hold the hill to win.", "First to 3:00, or top 3 after 15:00.", "Setup: /koth");
    }

    @Override
    public synchronized void enable() {
        if (enabled) return;
        MiniEventsAPI.getRegistry().register(KothEvent.TYPE_ID, context -> {
            KothConfig settings = config.get();
            KothConfig.Arena arena = pendingArena != null ? pendingArena : settings.pickRandomArena().getValue();
            pendingArena = null;
            return new KothEvent(settings, arena, context.anchorLocation().getWorld(), rewards);
        });
        registerSchedule();
        enabled = true;
    }

    @Override
    public synchronized void disable() {
        if (!enabled) return;
        enabled = false;
        MiniEventsAPI.getManager().stopAllByType(KothEvent.TYPE_ID, EndReason.CANCELLED);
        MiniEventsAPI.getScheduleManager().unregisterSchedule(KothEvent.TYPE_ID);
        MiniEventsAPI.getRegistry().unregister(KothEvent.TYPE_ID);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** After /koth reload: picks up schedule changes. A running game keeps its old settings until it ends. */
    public synchronized void reload() {
        if (!enabled) return;
        MiniEventsAPI.getScheduleManager().unregisterSchedule(KothEvent.TYPE_ID);
        registerSchedule();
    }

    /** Starts a game right now with a random arena (used by /koth start). */
    public @NotNull StartResult startNow() {
        return startNow(null);
    }

    /** Starts a game right now with a specific arena ID, or random if null (used by /koth start [arena]). */
    public synchronized @NotNull StartResult startNow(@Nullable String arenaId) {
        if (!enabled) return StartResult.MODULE_OFF;
        if (MiniEventsAPI.getManager().hasActiveOfType(KothEvent.TYPE_ID)) return StartResult.ALREADY_RUNNING;

        KothConfig settings = config.get();
        if (settings.arenas == null || settings.arenas.isEmpty()) return StartResult.NO_ARENAS;

        KothConfig.Arena arena;
        if (arenaId == null || arenaId.isBlank()) {
            arena = settings.pickRandomArena().getValue();
        } else {
            arena = settings.arenas.get(arenaId.toLowerCase());
            if (arena == null) return StartResult.ARENA_NOT_FOUND;
        }

        EventContext context = buildContext(arena);
        if (context == null) return StartResult.WORLD_MISSING;

        this.pendingArena = arena;
        MiniEventsAPI.getManager().createAndStart(KothEvent.TYPE_ID, context);
        return StartResult.STARTED;
    }

    /** Lets MiniEvents start KOTH every few hours. Skipped if fewer than min-players are online. */
    private void registerSchedule() {
        KothConfig settings = config.get();
        if (!settings.schedule.enabled) return;

        MiniEventsAPI.getScheduleManager().registerSchedule(new EventScheduleDefinition(
                KothEvent.TYPE_ID,
                Duration.ofHours(Math.max(1, settings.schedule.everyHours)),
                Math.max(0, settings.schedule.minPlayers),
                false,
                rotation -> buildScheduledContext(rotation)
        ));
    }

    /** Picks an arena for scheduled runs (rotates through configured arenas in order). */
    private synchronized @Nullable EventContext buildScheduledContext(int rotation) {
        KothConfig settings = config.get();
        if (settings.arenas == null || settings.arenas.isEmpty()) return null;

        List<KothConfig.Arena> arenaList = List.copyOf(settings.arenas.values());
        KothConfig.Arena chosen = arenaList.get(Math.floorMod(rotation, arenaList.size()));

        EventContext context = buildContext(chosen);
        if (context != null) {
            this.pendingArena = chosen;
        }
        return context;
    }

    /** Where the game happens: the middle of the chosen arena's zone. Null if the world isn't loaded. */
    private @Nullable EventContext buildContext(@NotNull KothConfig.Arena arena) {
        World world = Bukkit.getWorld(arena.world);
        if (world == null) return null;
        return new EventContext(arena.toBoundingBox().getCenter().toLocation(world), null);
    }
}
