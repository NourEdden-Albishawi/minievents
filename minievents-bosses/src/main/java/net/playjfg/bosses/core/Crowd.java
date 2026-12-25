package net.playjfg.bosses.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * The players around a boss. A fight needs them many times in every tick: for attacks, sounds, boss bars, models. Each
 * time, the server would go through everything that's near, so every arrow, dropped item and piece of an effect too.
 * This looks for players twice a second instead, and answers from its list in between.
 */
final class Crowd {

    /** Ticks between two searches. Someone who teleports next to the boss is noticed this late at most. */
    private static final int SEARCH_TICKS = 10;
    /** Farther than anything ever asks for, so nobody can run there without being on the list already. */
    private static final double RANGE = 192;
    /** Who's this close counts for {@link #isLarge}. */
    private static final double NEAR = 64;
    /** A range always goes to the edge of a player, not to their middle. */
    private static final double HALF_WIDTH = 0.3, HEIGHT = 1.8;

    private final BossFight fight;
    /** From so many players on it's a large one. */
    private final int large;

    private final List<Player> found = new ArrayList<>();
    private boolean searched;
    private int searchedAt;

    // Those of them who are here in this tick, and where. Three numbers for each player.
    private Player[] players = new Player[32];
    private double[] places = new double[players.length * 3];
    private int size;
    private int lookedAt;

    private volatile boolean isLarge;

    /** @param large 0 = it's never a large one */
    Crowd(@NotNull BossFight fight, int large) {
        this.fight = fight;
        this.large = large;
    }

    /** So many players are close that every one of them should be sent a bit less. Any thread. */
    boolean isLarge() {
        return isLarge;
    }

    /**
     * Players within so many blocks in each direction, like {@link Location#getNearbyPlayers(double)}. Some may belong
     * to another thread, so check that before touching them. Any thread that owns the place.
     */
    @NotNull Collection<Player> within(@NotNull Location at, double radius) {
        Mob boss = fight.boss();
        // The list belongs to the boss's thread. Everyone else has to look for themselves.
        if (boss == null || !Bukkit.isOwnedByCurrentRegion(boss) || !boss.getWorld().equals(at.getWorld())) return at.getNearbyPlayers(radius);
        look(boss);
        List<Player> near = new ArrayList<>();
        double x = at.getX(), y = at.getY(), z = at.getZ(), wide = radius + HALF_WIDTH;
        for (int i = 0, p = 0; i < size; i++, p += 3) {
            if (Math.abs(places[p] - x) >= wide || Math.abs(places[p + 2] - z) >= wide) continue;
            if (places[p + 1] - y >= radius || y - places[p + 1] >= radius + HEIGHT) continue;
            near.add(players[i]);
        }
        return near;
    }

    /** Where everyone is. Only the first question in a tick has to do this. */
    private void look(@NotNull Mob boss) {
        int now = Bukkit.getCurrentTick();
        if (searched && lookedAt == now) return;
        lookedAt = now;
        World world = boss.getWorld();
        Location at = boss.getLocation();
        // Every region counts its own ticks, so they can jump when the boss gets to another one.
        boolean search = !searched || now < searchedAt || now - searchedAt >= SEARCH_TICKS;
        if (search) {
            searched = true;
            searchedAt = now;
            found.clear();
        }

        size = 0;
        int near = 0;
        Location place = at.clone();
        for (Player player : search ? world.getPlayers() : found) {
            if (!Bukkit.isOwnedByCurrentRegion(player)) continue;
            player.getLocation(place);
            if (!world.equals(place.getWorld())) continue;
            double away = Math.max(Math.abs(place.getX() - at.getX()), Math.abs(place.getZ() - at.getZ()));
            if (away > RANGE) continue;
            if (search) found.add(player);
            if (away <= NEAR) near++;
            if (size == players.length) grow();
            players[size] = player;
            places[size * 3] = place.getX();
            places[size * 3 + 1] = place.getY();
            places[size * 3 + 2] = place.getZ();
            size++;
        }
        isLarge = large > 0 && near >= large;
    }

    private void grow() {
        players = Arrays.copyOf(players, size * 2);
        places = Arrays.copyOf(places, size * 6);
    }
}
