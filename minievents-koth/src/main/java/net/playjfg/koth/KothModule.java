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
import java.util.function.Supplier;

/**
 * KOTH's on/off switch in /minievent modules.
 * While it's off, KOTH isn't registered anywhere and uses nothing.
 */
public final class KothModule implements EventModule {

    /** Why /koth start can fail, so the command can tell the admin. */
    public enum StartResult { STARTED, MODULE_OFF, ALREADY_RUNNING, WORLD_MISSING }

    private final Supplier<KothConfig> config;
    private final RewardService rewards;
    private volatile boolean enabled;

    /** The config comes from a supplier, so after a reload we always read the newest one. */
    public KothModule(@NotNull Supplier<KothConfig> config, @NotNull RewardService rewards) {
        this.config = config;
        this.rewards = rewards;
    }

    @Override public @NotNull String id() { return KothEvent.TYPE_ID; } // saved in modules.yml, never change it
    @Override public @NotNull String displayName() { return "King of the Hill"; }
    @Override public @NotNull Material icon() { return Material.GOLDEN_HELMET; }

    @Override
    public @NotNull List<String> description() {
        return List.of("Hold the hill to win.", "First to 3:00, or top 3 after 15:00.", "Setup: /koth");
    }

    @Override
    public synchronized void enable() {
        if (enabled) return;
        MiniEventsAPI.getRegistry().register(KothEvent.TYPE_ID,
                context -> new KothEvent(config.get(), context.anchorLocation().getWorld(), rewards));
        registerSchedule();
        enabled = true;
    }

    @Override
    public synchronized void disable() {
        if (!enabled) return;
        enabled = false;
        // Turning it off mid-game cancels the game. Cancelled games give no rewards.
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

    /** Starts a game right now (used by /koth start). */
    public @NotNull StartResult startNow() {
        if (!enabled) return StartResult.MODULE_OFF;
        if (MiniEventsAPI.getManager().hasActiveOfType(KothEvent.TYPE_ID)) return StartResult.ALREADY_RUNNING;

        EventContext context = buildContext();
        if (context == null) return StartResult.WORLD_MISSING;

        MiniEventsAPI.getManager().createAndStart(KothEvent.TYPE_ID, context);
        return StartResult.STARTED;
    }

    /** Lets MiniEvents start KOTH every few hours. Skipped if fewer than min-players are online. */
    private void registerSchedule() {
        KothConfig settings = config.get();
        if (!settings.scheduleEnabled()) return;

        MiniEventsAPI.getScheduleManager().registerSchedule(new EventScheduleDefinition(
                KothEvent.TYPE_ID,
                Duration.ofHours(settings.everyHours()),
                settings.minPlayers(),
                false,                      // never two KOTH games at once
                rotation -> buildContext()  // one zone, so the rotation number isn't used
        ));
    }

    /** Where the game happens: the middle of the zone. Null if the world isn't loaded. */
    private @Nullable EventContext buildContext() {
        KothConfig settings = config.get();
        World world = Bukkit.getWorld(settings.world());
        if (world == null) return null;
        return new EventContext(settings.box().getCenter().toLocation(world), null);
    }
}
