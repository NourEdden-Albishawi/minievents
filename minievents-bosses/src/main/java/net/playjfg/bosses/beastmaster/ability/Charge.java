package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** One run of the beast: it marks a lane, then storms along it and throws aside whoever is still there. */
final class Charge {

    /** Shorter than this there's no room to run. */
    private static final int MIN_LENGTH = 3;
    /** Ticks without getting anywhere before it gives up. */
    private static final int STUCK_TICKS = 4;

    private final Lane lane;
    private final int windupTicks;
    private final double speed;
    private final double damage;
    private final double knockback;
    private final Set<UUID> hit = new HashSet<>();
    private int ticks;
    private int stuck;
    private double reached;

    Charge(@NotNull BossFight fight, @NotNull Mob beast, @NotNull Player target, double length, double width,
           int windupTicks, double speed, double damage, double knockback) {
        Vector toward = BossMoves.toward(beast, target.getLocation());
        if (toward.lengthSquared() < 0.01) toward = new Vector(1, 0, 0);
        this.lane = new Lane(fight, beast.getLocation(), toward, length, width);
        this.windupTicks = Math.max(1, windupTicks);
        this.speed = Math.clamp(speed, 0.2, 3);
        this.damage = damage;
        this.knockback = knockback;
        fight.animate(beast, "paw", 0);
        fight.sound("charge", beast.getLocation());
        if (lane.length() >= MIN_LENGTH) lane.draw(fight, this.windupTicks, BeastFx.DANGER);
    }

    /** Ends the beast's running animation. Null does nothing. */
    static void rest(@NotNull BossFight fight, @Nullable Mob beast) {
        fight.stopAnimation(beast, "paw");
        fight.stopAnimation(beast, "gallop");
    }

    /** @return true once it's over */
    boolean tick(@NotNull BossFight fight, @NotNull Mob beast) {
        if (lane.length() < MIN_LENGTH) return true;
        ticks++;
        beast.getPathfinder().stopPathfinding();
        BossMoves.face(beast, lane.direction());
        Location at = beast.getLocation();

        double wide = beast.getWidth();
        if (ticks <= windupTicks) {
            if (ticks % 6 == 3) { // scraping its feet
                Location foot = at.clone().add(lane.direction().multiply(wide * 0.3));
                fight.fx().burst(foot, 3, 1.6, 1.2, Look.ground(foot), BeastFx.DIRT);
                fight.ground().shake(foot, 1.5, 0.2, 3);
            }
            if (ticks == windupTicks) fight.roar();
            return false;
        }

        if (ticks == windupTicks + 1) {
            fight.animate(beast, "gallop", 0);
            BeastFx.hooves(fight, at, 10, wide);
            fight.fx().ring(at, 1, wide * 1.8, 6, 0.4f, BeastFx.AMBER);
        }
        double along = lane.along(at);
        double left = lane.length() - along;
        stuck = along - reached < 0.1 ? stuck + 1 : 0;
        reached = Math.max(reached, along);
        trample(fight, at, along, beast.getWidth() / 2 + 1);
        if (left <= 0.3 || stuck >= STUCK_TICKS || ticks > windupTicks + lane.length() / speed + 20) {
            beast.setVelocity(new Vector(0, Math.min(0, beast.getVelocity().getY()), 0));
            // It digs its hooves in, and the ground is pushed up in front of it.
            Location front = at.clone().add(lane.direction().multiply(wide * 0.8));
            fight.sound("charge-stop", at);
            BeastFx.hooves(fight, front, 14, 2.4);
            fight.ground().wave(front, 0, 3.5, 0.8, 0.9, 24);
            return true;
        }
        beast.setVelocity(lane.direction().multiply(Math.min(speed, left)).setY(beast.getVelocity().getY()));
        if (ticks % 2 == 0) {
            BeastFx.hooves(fight, at, 2, wide * 0.8);
            fight.ground().shake(at, wide * 0.8, 0.45, 5);
        }
        if (ticks % 5 == 1) fight.sound("charge-gallop", at);
        return false;
    }

    /** Hits each player in front of or under it once. */
    private void trample(@NotNull BossFight fight, @NotNull Location at, double along, double reach) {
        for (Player player : fight.fighters(reach + 6)) {
            double gap = lane.along(player.getLocation()) - along;
            if (gap < -reach || gap > reach + speed || !lane.covers(player)) continue;
            if (Math.abs(player.getY() - at.getY()) > 3 || !hit.add(player.getUniqueId())) continue;
            fight.hurt(player, damage);
            if (knockback > 0) {
                player.setVelocity(lane.outwards(player).multiply(knockback).add(lane.direction().multiply(knockback / 2)).setY(0.45));
            }
            fight.sound("charge-hit", player.getLocation());
            fight.fx().flash(player.getLocation().add(0, 1, 0), 1.2f, BeastFx.GLINT);
        }
    }
}
