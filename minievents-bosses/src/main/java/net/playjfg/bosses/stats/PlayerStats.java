package net.playjfg.bosses.stats;

import org.jetbrains.annotations.NotNull;

/** One player's numbers for one boss, or for all of them together. */
public record PlayerStats(long fights, long kills, long wins, long summoned, double damage, double best) {

    public static final PlayerStats NONE = new PlayerStats(0, 0, 0, 0, 0, 0);

    public @NotNull PlayerStats plus(@NotNull PlayerStats other) {
        return new PlayerStats(fights + other.fights, kills + other.kills, wins + other.wins, summoned + other.summoned,
                damage + other.damage, Math.max(best, other.best));
    }

    public double get(@NotNull Stat stat) {
        return switch (stat) {
            case KILLS -> kills;
            case DAMAGE -> damage;
            case BEST -> best;
            case WINS -> wins;
            case FIGHTS -> fights;
            case SUMMONED -> summoned;
        };
    }
}
