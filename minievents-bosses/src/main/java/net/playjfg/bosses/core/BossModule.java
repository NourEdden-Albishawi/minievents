package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.module.EventModule;
import net.playjfg.minievents.api.schedule.EventScheduleDefinition;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One boss's on/off switch in /minievent modules, plus its schedule and spawn selection.
 * While it's off, the boss isn't registered anywhere and uses nothing.
 * To add a boss: extend this and {@link BossFight}, then add it to the {@link BossRegistry}.
 */
public abstract class BossModule implements EventModule {

    /** Why a start can fail, so the command can tell the admin. */
    public enum StartResult {
        STARTED,
        MODULE_OFF,
        ALREADY_RUNNING,
        NO_SPAWNS,
        SPAWN_NOT_FOUND,
        WORLD_MISSING
    }

    private final BossRegistry registry;
    private final Map<UUID, BossFight> fightsByBoss = new ConcurrentHashMap<>();
    private volatile boolean enabled;

    protected BossModule(@NotNull BossRegistry registry) {
        this.registry = registry;
    }

    // ---- What each boss provides ----

    /** Plain name for admin messages, like "Titan". Players see the name from its config file. */
    public abstract @NotNull String name();

    /** The boss's current settings, from its own config file. */
    public abstract @NotNull BossSettings settings();

    protected abstract @NotNull BossFight createFight(@NotNull String spawnName, @NotNull Location spawn);

    /** Kinds of fixed spots /boss setpoint accepts. Each needs a list in {@link BossesConfig.SpawnPoint#entries}. */
    public @NotNull List<String> pointKinds() {
        return List.of();
    }

    /** What a minion drops when a player kills it. Rolled fresh for each kill. */
    public @NotNull List<ItemStack> minionDrops() {
        return List.of();
    }

    /** The death-messages key for players killed by a minion. */
    public @NotNull String minionDeathKey() {
        return "minion";
    }

    /** True if this player should see the bosses' 3D models. */
    boolean seesModels(@NotNull Player player) {
        return registry.seesModels(player);
    }

    // ---- On and off ----

    @Override
    public synchronized void enable() {
        if (enabled) return;
        MiniEventsAPI.getRegistry().register(id(), context -> createFight(
                context.presetId() == null ? "spawn" : context.presetId(), context.anchorLocation()));
        registerSchedule();
        enabled = true;
    }

    @Override
    public synchronized void disable() {
        if (!enabled) return;
        enabled = false;
        MiniEventsAPI.getManager().stopAllByType(id(), EndReason.CANCELLED);
        MiniEventsAPI.getScheduleManager().unregisterSchedule(id());
        MiniEventsAPI.getRegistry().unregister(id());
    }

    /** After /boss reload: picks up schedule changes. A running fight keeps its old settings. */
    public synchronized void reload() {
        if (!enabled) return;
        MiniEventsAPI.getScheduleManager().unregisterSchedule(id());
        registerSchedule();
    }

    // ---- Running fights ----

    void track(@NotNull Entity entity, @NotNull BossFight fight) {
        fightsByBoss.put(entity.getUniqueId(), fight);
    }

    void untrack(@NotNull Entity entity) {
        fightsByBoss.remove(entity.getUniqueId());
    }

    /** The fight this entity is the boss of, or null. */
    public @Nullable BossFight fightOf(@NotNull Entity entity) {
        return fightsByBoss.get(entity.getUniqueId());
    }

    /** This boss's rising or running fight, or null. */
    public @Nullable BossFight activeFight() {
        return MiniEventsAPI.getManager().getActiveByType(id()) instanceof BossFight fight ? fight : null;
    }

    // ---- Starting ----

    /** Starts a fight now at a named spawn, or a random one if null. */
    public @NotNull StartResult startNow(@Nullable String spawnName) {
        // One lock for every boss, so two different bosses can't both pass the check at once.
        synchronized (registry) {
            return start(spawnName);
        }
    }

    private synchronized @NotNull StartResult start(@Nullable String spawnName) {
        if (!enabled) return StartResult.MODULE_OFF;
        if (registry.activeFight() != null) return StartResult.ALREADY_RUNNING;

        Map<String, BossesConfig.SpawnPoint> spawns = settings().spawns();
        if (spawns == null || spawns.isEmpty()) return StartResult.NO_SPAWNS;

        String key;
        if (spawnName == null || spawnName.isBlank()) {
            List<String> keys = List.copyOf(spawns.keySet());
            key = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
        } else {
            key = spawnName.toLowerCase(Locale.ROOT);
            if (!spawns.containsKey(key)) return StartResult.SPAWN_NOT_FOUND;
        }

        EventContext context = context(key, spawns.get(key));
        if (context == null) return StartResult.WORLD_MISSING;
        MiniEventsAPI.getManager().createAndStart(id(), context);
        return StartResult.STARTED;
    }

    private void registerSchedule() {
        BossesConfig.Schedule schedule = settings().schedule();
        if (!schedule.enabled) return;

        MiniEventsAPI.getScheduleManager().registerSchedule(new EventScheduleDefinition(
                id(),
                Duration.ofHours(Math.max(1, schedule.everyHours)),
                Math.max(0, schedule.minPlayers),
                false,
                this::scheduledContext
        ));
    }

    /** Scheduled runs go through the spawns in order. Null skips this run. */
    private @Nullable EventContext scheduledContext(int rotation) {
        if (registry.activeFight() != null) return null; // another boss is up
        Map<String, BossesConfig.SpawnPoint> spawns = settings().spawns();
        if (spawns == null || spawns.isEmpty()) return null;
        List<String> keys = List.copyOf(spawns.keySet());
        String key = keys.get(Math.floorMod(rotation, keys.size()));
        return context(key, spawns.get(key));
    }

    /** The spawn's name travels in the preset id, so the factory above knows which one was picked. */
    private static @Nullable EventContext context(@NotNull String name, @NotNull BossesConfig.SpawnPoint point) {
        Location location = point.toLocation();
        return location == null ? null : new EventContext(location, name);
    }
}
