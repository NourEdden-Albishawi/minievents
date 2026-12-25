package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.reward.BossRewardService;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Every boss the plugin knows, by id. Filled once in onEnable and never changed after. */
public final class BossRegistry {

    /** Told about every fight that's over, for the stats. */
    @FunctionalInterface
    public interface FightLog {
        /** @param ranked everyone who did damage, best first */
        void ended(@NotNull String boss, boolean killed, boolean escaped, @NotNull List<BossRewardService.Ranked> ranked);
    }

    private final Map<String, BossModule> modules = new LinkedHashMap<>();
    /** The bosses and mounts of all fights. Asked on every hit on the server, so it's one lookup and mostly empty. */
    final Map<UUID, BossFight> fightsByMob = new ConcurrentHashMap<>();
    private final Supplier<BossesConfig> settings;
    private final Predicate<Player> seesModels;
    private final Predicate<Player> hasPack;
    private volatile FightLog log = (boss, killed, escaped, ranked) -> {};

    /**
     * @param settings   for what all bosses share
     * @param seesModels which players see the bosses' 3D models: those with the resource pack, unless models are turned off
     * @param hasPack    which players have the resource pack, so they hear the pack's own sounds
     */
    public BossRegistry(@NotNull Supplier<BossesConfig> settings, @NotNull Predicate<Player> seesModels, @NotNull Predicate<Player> hasPack) {
        this.settings = settings;
        this.seesModels = seesModels;
        this.hasPack = hasPack;
    }

    @NotNull BossesConfig settings() {
        return settings.get();
    }

    boolean seesModels(@NotNull Player player) {
        return seesModels.test(player);
    }

    boolean hasPack(@NotNull Player player) {
        return hasPack.test(player);
    }

    public void logFights(@NotNull FightLog log) {
        this.log = log;
    }

    @NotNull FightLog log() {
        return log;
    }

    public void add(@NotNull BossModule module) {
        modules.put(module.id(), module);
    }

    public @NotNull Collection<BossModule> all() {
        return Collections.unmodifiableCollection(modules.values());
    }

    public @NotNull List<String> ids() {
        return List.copyOf(modules.keySet());
    }

    public @Nullable BossModule get(@NotNull String id) {
        return modules.get(id.toLowerCase(Locale.ROOT));
    }

    /** The boss that is rising or fighting right now. Only one can be active at a time. */
    public @Nullable BossFight activeFight() {
        for (BossModule module : modules.values()) {
            BossFight fight = module.activeFight();
            if (fight != null) return fight;
        }
        return null;
    }

    /** The fight whose boss is in the world right now, or null. Cheaper than {@link #activeFight}. */
    public @Nullable BossFight spawnedFight() {
        if (fightsByMob.isEmpty()) return null;
        for (BossFight fight : fightsByMob.values()) return fight;
        return null;
    }

    /** The fight this entity is the boss of, or null. */
    public @Nullable BossFight fightOf(@NotNull Entity entity) {
        return fightsByMob.isEmpty() ? null : fightsByMob.get(entity.getUniqueId());
    }

    /** The boss type an entity belongs to (as boss, minion or effect), read from its tag. Works after the fight is gone. */
    public @Nullable BossModule moduleOf(@NotNull Entity entity) {
        PersistentDataContainer tags = entity.getPersistentDataContainer();
        if (tags.isEmpty()) return null;
        String id = tags.get(BossFight.BOSS_TAG, PersistentDataType.STRING);
        if (id == null) id = tags.get(BossFight.SPAWNED_TAG, PersistentDataType.STRING);
        return id == null ? null : modules.get(id);
    }
}
