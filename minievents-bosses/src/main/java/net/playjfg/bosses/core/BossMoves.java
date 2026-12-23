package net.playjfg.bosses.core;

import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Small movement helpers for abilities that steer the boss themselves. Boss thread only. */
public final class BossMoves {

    private BossMoves() {}

    /** Where to go from the boss, ignoring height. Its length is the distance. */
    public static @NotNull Vector toward(@NotNull Mob boss, @NotNull Location to) {
        return to.toVector().subtract(boss.getLocation().toVector()).setY(0);
    }

    public static void face(@NotNull Mob boss, @NotNull Vector direction) {
        if (direction.lengthSquared() < 0.01) return;
        boss.setRotation(boss.getLocation().setDirection(direction.clone().setY(0)).getYaw(), 0);
    }

    /** Pushes the boss along the ground, at most {@code speed} blocks this tick and never past {@code stopAt} blocks away. */
    public static void push(@NotNull Mob boss, @NotNull Vector toward, double speed, double stopAt) {
        double distance = toward.length();
        double step = Math.min(Math.clamp(speed, 0, 3), distance - stopAt);
        if (step <= 0) return;
        boss.setVelocity(toward.clone().multiply(step / distance).setY(boss.getVelocity().getY()));
    }

    public static boolean inFront(@NotNull Mob boss, @NotNull Vector facing, @NotNull Player player) {
        Vector to = toward(boss, player.getLocation());
        return to.lengthSquared() <= 1 || to.dot(facing) >= 0;
    }

    public static @Nullable Player random(@NotNull List<Player> players) {
        return players.isEmpty() ? null : players.get(ThreadLocalRandom.current().nextInt(players.size()));
    }

    /** False if going there would get the boss teleported back to its spawn. */
    public static boolean inLeash(@NotNull BossFight fight, @NotNull Location at) {
        double leash = fight.settings().boss().leashRadius;
        return leash <= 0 || at.distanceSquared(fight.getAnchorLocation()) <= leash * leash;
    }

    /** The same player again, if they are still fighting within range. */
    public static @Nullable Player find(@NotNull BossFight fight, @Nullable UUID id, double range) {
        for (Player player : fight.fighters(range)) {
            if (player.getUniqueId().equals(id)) return player;
        }
        return null;
    }
}
