package net.playjfg.bosses.core;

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
import java.util.function.Predicate;

/** Every boss the plugin knows, by id. Filled once in onEnable and never changed after. */
public final class BossRegistry {

    private final Map<String, BossModule> modules = new LinkedHashMap<>();
    private final Predicate<Player> seesModels;

    /** @param seesModels which players see the bosses' 3D models: those with the resource pack */
    public BossRegistry(@NotNull Predicate<Player> seesModels) {
        this.seesModels = seesModels;
    }

    boolean seesModels(@NotNull Player player) {
        return seesModels.test(player);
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

    /** The fight this entity is the boss of, or null. */
    public @Nullable BossFight fightOf(@NotNull Entity entity) {
        for (BossModule module : modules.values()) {
            BossFight fight = module.fightOf(entity);
            if (fight != null) return fight;
        }
        return null;
    }

    /** The boss type an entity belongs to (as boss, minion or effect), read from its tag. Works after the fight is gone. */
    public @Nullable BossModule moduleOf(@NotNull Entity entity) {
        PersistentDataContainer tags = entity.getPersistentDataContainer();
        String id = tags.get(BossFight.BOSS_TAG, PersistentDataType.STRING);
        if (id == null) id = tags.get(BossFight.SPAWNED_TAG, PersistentDataType.STRING);
        return id == null ? null : modules.get(id);
    }
}
