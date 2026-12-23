package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;

/** One ravager of a stampede. It runs down its lane and vanishes. Only a golden one can be hit, and one hit is enough. */
final class GhostRavager {

    /** Ticks without getting anywhere before it vanishes. */
    private static final int STUCK_TICKS = 4;

    private final Ravager mob;
    private final @Nullable BlockDisplay marker;
    private final Lane lane;
    private final boolean golden;
    private int runTicks;
    private int stuck;
    private double reached;

    private GhostRavager(@NotNull Ravager mob, @Nullable BlockDisplay marker, @NotNull Lane lane, boolean golden) {
        this.mob = mob;
        this.marker = marker;
        this.lane = lane;
        this.golden = golden;
    }

    /** Null if the start of the lane isn't on this thread. */
    static @Nullable GhostRavager spawn(@NotNull BossFight fight, @NotNull Lane lane, double scale, boolean golden) {
        double size = Math.clamp(scale, 0.1, 5);
        Location at = lane.start().setDirection(lane.direction());
        Ravager mob = fight.spawnTracked(at, Ravager.class, ghost -> {
            ghost.setAware(false); // it only goes where it's pushed
            ghost.setSilent(true);
            ghost.setCollidable(false);
            ghost.setCanJoinRaid(false);
            ghost.setInvulnerable(!golden);
            ghost.setGlowing(golden);
            BossFight.setAttribute(ghost, Attribute.SCALE, size);
            BossFight.setAttribute(ghost, Attribute.STEP_HEIGHT, 1.1);
            BossFight.setAttribute(ghost, Attribute.KNOCKBACK_RESISTANCE, 1);
            if (golden) {
                BossFight.setAttribute(ghost, Attribute.MAX_HEALTH, 1);
                ghost.setHealth(0.1); // any hit counts, even a weak one
                ghost.getPersistentDataContainer().set(BossFight.OBJECT_TAG, PersistentDataType.BYTE, (byte) 1);
            }
        });
        if (mob == null) return null;
        BlockDisplay marker = !golden ? null : fight.spawnTracked(at, BlockDisplay.class, d -> {
            d.setBlock(Material.GOLD_BLOCK.createBlockData());
            d.setGlowing(true);
            d.setGlowColorOverride(Color.fromRGB(0xFFC933));
            d.setTransformation(DisplayFx.cube(0, 0, 0, (float) size, 0));
        });
        if (marker != null) mob.addPassenger(marker);
        return new GhostRavager(mob, marker, lane, golden);
    }

    /** A player hit this golden one. */
    boolean wasStruck() {
        return golden && mob.isDead();
    }

    /** Waits at the start of its lane. */
    void idle() {
        smoke(2);
    }

    /** @return true once it's at the end of its lane or can't go on */
    boolean run(double speed) {
        if (!mob.isValid() || !Bukkit.isOwnedByCurrentRegion(mob)) return true;
        runTicks++;
        double along = lane.along(mob.getLocation());
        double left = lane.length() - along;
        stuck = along - reached < 0.1 ? stuck + 1 : 0;
        reached = Math.max(reached, along);
        if (left <= 0.3 || stuck >= STUCK_TICKS || runTicks > lane.length() / speed + 20) return true;
        BossMoves.face(mob, lane.direction());
        mob.setVelocity(lane.direction().multiply(Math.min(speed, left)).setY(mob.getVelocity().getY()));
        smoke(3);
        return false;
    }

    /** Hits players in its way. {@code hit} is shared by the whole line, so nobody is hit twice by it. */
    void trample(@NotNull BossFight fight, @NotNull Iterable<Player> players, @NotNull Set<UUID> hit, double damage, double knockback) {
        if (!mob.isValid() || !Bukkit.isOwnedByCurrentRegion(mob)) return;
        Location at = mob.getLocation();
        double along = lane.along(at), reach = mob.getWidth() / 2 + 0.6;
        for (Player player : players) {
            if (Math.abs(lane.along(player.getLocation()) - along) > reach || !lane.covers(player)) continue;
            if (Math.abs(player.getY() - at.getY()) > 3 || !hit.add(player.getUniqueId())) continue;
            fight.hurt(player, damage);
            if (knockback > 0) player.setVelocity(lane.direction().multiply(knockback).setY(0.4));
            at.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ATTACK, 1.5f, 1.2f);
        }
    }

    @NotNull Location location() {
        return mob.getLocation();
    }

    /** Takes it away. A struck one stays for its death animation. */
    void vanish(@NotNull BossFight fight) {
        if (marker != null) fight.removeLater(marker, 0);
        if (wasStruck()) return;
        if (Bukkit.isOwnedByCurrentRegion(mob)) smoke(20);
        fight.removeLater(mob, 0);
    }

    private void smoke(int count) {
        double spread = mob.getWidth() / 3;
        Location middle = mob.getLocation().add(0, mob.getHeight() / 2, 0);
        if (golden) middle.getWorld().spawnParticle(Particle.WAX_ON, middle, count, spread, spread, spread, 0);
        else middle.getWorld().spawnParticle(Particle.SOUL, middle, count, spread, spread, spread, 0.01);
    }
}
