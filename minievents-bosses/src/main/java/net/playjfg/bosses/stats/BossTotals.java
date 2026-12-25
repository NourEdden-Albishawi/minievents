package net.playjfg.bosses.stats;

import org.jetbrains.annotations.NotNull;

/** How often one boss, or all of them together, spawned, died and got away, and all damage players did to it. */
public record BossTotals(long spawned, long killed, long escaped, double damage) {

    public static final BossTotals NONE = new BossTotals(0, 0, 0, 0);

    public @NotNull BossTotals plus(@NotNull BossTotals other) {
        return new BossTotals(spawned + other.spawned, killed + other.killed, escaped + other.escaped, damage + other.damage);
    }
}
