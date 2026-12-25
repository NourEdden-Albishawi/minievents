package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The config sections every boss has. Each boss's own config file implements this,
 * so the shared fight code never needs to know which boss it is running.
 */
public interface BossSettings {

    @NotNull BossesConfig.Schedule schedule();
    @NotNull BossesConfig.Boss boss();
    @NotNull BossesConfig.Rewards rewards();
    @NotNull BossesConfig.Visuals visuals();
    @NotNull BossesConfig.Arena arena();
    @NotNull BossesConfig.Sounds sounds();
    @NotNull BossesConfig.Hud hud();
    @NotNull BossesConfig.Messages messages();

    /** A second boss that this one rides, with its own health. Null for most bosses. */
    default @Nullable BossesConfig.Mount mount() {
        return null;
    }

    @Nullable Map<String, BossesConfig.SpawnPoint> spawns();
    void setSpawns(@NotNull Map<String, BossesConfig.SpawnPoint> spawns);

    int firstDelaySeconds();
    int gapSeconds();

    /** The ultimate fires once when the boss drops to this percent of its health. */
    double ultimateHealthPercent();

    /** How far minions look for players. */
    double minionTargetRange();
}
