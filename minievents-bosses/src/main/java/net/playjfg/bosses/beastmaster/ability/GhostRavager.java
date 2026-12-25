package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** One ravager of a stampede. It runs down its lane and vanishes. Only a golden one can be hit, and one hit is enough. */
final class GhostRavager {

    /** Ticks without getting anywhere before it vanishes. */
    private static final int STUCK_TICKS = 4;

    private final BossFight fight;
    private final Ravager mob;
    private final @Nullable BlockDisplay marker;
    private final Lane lane;
    private final boolean golden;
    private int runTicks;
    private int stuck;
    private double reached;

    private GhostRavager(@NotNull BossFight fight, @NotNull Ravager mob, @Nullable BlockDisplay marker, @NotNull Lane lane, boolean golden) {
        this.fight = fight;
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
            d.setTransformation(Pose.standing(0, 0, 0, (float) size, (float) size, (float) size, new Quaternionf()));
        });
        if (marker != null) mob.addPassenger(marker);
        fight.ground().cracks(at, 4, 2.4, 30, BeastFx.DIRT, golden ? BeastFx.AMBER : BeastFx.SPIRIT);
        return new GhostRavager(fight, mob, marker, lane, golden);
    }

    /** A player hit this golden one. */
    boolean wasStruck() {
        return golden && mob.isDead();
    }

    /** Waits at the start of its lane. */
    void idle() {
        mist(1);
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
        if (runTicks % (fight.isCrowded() ? 4 : 2) == 0) mist(1);
        if (runTicks % 4 == 1) fight.ground().shake(mob.getLocation(), 1.6, 0.4, 2);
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
            fight.sound("charge-hit", player.getLocation(), 1.15);
        }
    }

    @NotNull Location location() {
        return mob.getLocation();
    }

    /** Takes it away. A struck one stays for its death animation. */
    void vanish(@NotNull BossFight fight) {
        if (marker != null) fight.removeLater(marker, 0);
        if (wasStruck()) return;
        if (Bukkit.isOwnedByCurrentRegion(mob)) {
            Location middle = mob.getLocation().add(0, mob.getHeight() / 2, 0);
            fight.fx().puff(middle, 7, mob.getWidth() * 0.8, 0.9f, look(), BeastFx.PALE_DUST);
        }
        fight.removeLater(mob, 0);
    }

    private @NotNull Look look() {
        return golden ? BeastFx.GOLD : BeastFx.SPIRIT;
    }

    /** Pieces of its spirit rise from it and stay behind. */
    private void mist(int count) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double wide = mob.getWidth() / 2, high = mob.getHeight();
        for (int i = 0; i < count; i++) {
            Location from = mob.getLocation().add(random.nextDouble(-wide, wide), high * random.nextDouble(0.3, 1), random.nextDouble(-wide, wide));
            fight.fx().fly(from, from.clone().add(0, random.nextDouble(0.6, 1.5), 0), 11, (float) random.nextDouble(0.25, 0.5), look());
        }
    }
}
