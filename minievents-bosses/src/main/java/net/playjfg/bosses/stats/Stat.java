package net.playjfg.bosses.stats;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What's counted for each player, per boss and for all bosses together. The id is used in placeholders. */
public enum Stat {
    /** Bosses that died in a fight the player did damage in. */
    KILLS("kills", "kills", true),
    /** All damage ever done to bosses. */
    DAMAGE("damage", "total_damage", true),
    /** Most damage in one fight. */
    BEST("best", "best_damage", true),
    /** Times on place 1 when the boss died. */
    WINS("wins", "wins", true),
    /** Fights with at least one hit, also those the boss got away from. */
    FIGHTS("fights", "fights", false),
    /** Bosses called with a Summoning Eye. */
    SUMMONED("summoned", "summoned", false);

    private final String id;
    final String column;
    /** Has a leaderboard, and an index in the database for it. */
    final boolean ranked;

    Stat(@NotNull String id, @NotNull String column, boolean ranked) {
        this.id = id;
        this.column = column;
        this.ranked = ranked;
    }

    public static @Nullable Stat fromId(@NotNull String id) {
        for (Stat stat : values()) {
            if (stat.id.equals(id)) return stat;
        }
        return null;
    }
}
