package net.playjfg.bosses.core.fx;

import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Where effects are shown: in a fight, which takes care of what it spawned, or just somewhere in the world. */
public interface Stage {

    @NotNull Plugin plugin();

    @NotNull BossesConfig.Visuals visuals();

    /** How many entities there are already, so there are never too many. */
    int spawnedCount();

    /** How many of its pieces an effect has right now. */
    default int piecesPercent() {
        return Math.max(0, visuals().debrisPercent);
    }

    /** From so many entities on there are no new pieces. */
    default int mostPieces() {
        return visuals().maxDisplays;
    }

    /** So many players are near that each of them should be sent less. */
    default boolean isCrowded() {
        return false;
    }

    /** Spawns something that's never saved. Null if this thread may not spawn it there. */
    <T extends Entity> @Nullable T spawnTracked(@NotNull Location at, @NotNull Class<T> type, @NotNull Consumer<T> setup);

    void removeLater(@NotNull Entity entity, long delayTicks);

    /** For the small effects of items, which don't belong to a fight. */
    static @NotNull Stage world(@NotNull Plugin plugin) {
        BossesConfig.Visuals visuals = new BossesConfig.Visuals();
        return new Stage() {
            @Override public @NotNull Plugin plugin() { return plugin; }
            @Override public @NotNull BossesConfig.Visuals visuals() { return visuals; }
            @Override public int spawnedCount() { return 0; }

            @Override
            public <T extends Entity> @Nullable T spawnTracked(@NotNull Location at, @NotNull Class<T> type, @NotNull Consumer<T> setup) {
                if (!Bukkit.isOwnedByCurrentRegion(at)) return null;
                return at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, entity -> {
                    entity.setPersistent(false);
                    setup.accept(entity);
                });
            }

            @Override
            public void removeLater(@NotNull Entity entity, long delayTicks) {
                entity.getScheduler().runDelayed(plugin, t -> entity.remove(), null, Math.max(1, delayTicks));
            }
        };
    }
}
