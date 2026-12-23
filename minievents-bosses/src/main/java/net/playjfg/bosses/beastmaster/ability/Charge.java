package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
        beast.getWorld().playSound(beast.getLocation(), Sound.ENTITY_RAVAGER_AMBIENT, 2f, 0.6f);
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

        if (ticks <= windupTicks) {
            if (ticks % 4 == 1) lane.draw();
            if (ticks % 3 == 0) dust(beast, at, 4); // scraping its feet
            if (ticks == windupTicks) at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_ROAR, 2f, 1.2f);
            return false;
        }

        if (ticks == windupTicks + 1) fight.animate(beast, "gallop", 0);
        double along = lane.along(at);
        double left = lane.length() - along;
        stuck = along - reached < 0.1 ? stuck + 1 : 0;
        reached = Math.max(reached, along);
        trample(fight, at, along, beast.getWidth() / 2 + 1);
        if (left <= 0.3 || stuck >= STUCK_TICKS || ticks > windupTicks + lane.length() / speed + 20) {
            beast.setVelocity(new Vector(0, Math.min(0, beast.getVelocity().getY()), 0));
            at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_STEP, 2f, 0.5f);
            dust(beast, at, 25);
            return true;
        }
        beast.setVelocity(lane.direction().multiply(Math.min(speed, left)).setY(beast.getVelocity().getY()));
        dust(beast, at, 6);
        if (ticks % 3 == 0) at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_STEP, 2f, 0.7f);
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
            at.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ATTACK, 1.5f, 0.7f);
        }
    }

    private static void dust(@NotNull Mob beast, @NotNull Location at, int count) {
        double spread = beast.getWidth() / 3;
        at.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, at.clone().add(0, 0.3, 0), count, spread, 0.1, spread, 0.01);
    }
}
