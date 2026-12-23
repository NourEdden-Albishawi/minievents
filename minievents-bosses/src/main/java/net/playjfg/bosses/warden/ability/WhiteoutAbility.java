package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * A blizzard blinds everyone while the boss vanishes and sneaks up on one player, leaving footprints.
 * Then it reappears behind them and strikes after a short tell.
 */
public final class WhiteoutAbility implements BossAbility {

    private final BossesConfig.Whiteout settings;
    private final Frostbite frostbite;
    private final Consumer<Boolean> vanish;
    private @Nullable UUID victim;
    private boolean leftFoot;

    /** @param vanish hides or shows the boss with everything it wears */
    public WhiteoutAbility(@NotNull BossesConfig.Whiteout settings, @NotNull Frostbite frostbite, @NotNull Consumer<Boolean> vanish) {
        this.settings = settings;
        this.frostbite = frostbite;
        this.vanish = vanish;
    }

    @Override public @NotNull String id() { return "whiteout"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        List<Player> players = fight.fighters(settings.range);
        if (boss == null || players.isEmpty()) return;

        victim = players.get(ThreadLocalRandom.current().nextInt(players.size())).getUniqueId();
        for (Player player : players) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, hideTicks() + 10, 0, false, false, true));
        }
        burst(boss);
        boss.getWorld().playSound(boss.getLocation(), Sound.ITEM_ELYTRA_FLYING, 0.8f, 1.6f);
        vanish.accept(true);
        fight.holdTarget(true); // without a target it walks but can't attack
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;
        int strikeAt = hideTicks() + Math.max(1, settings.strikeDelayTicks);

        if (ticks < hideTicks()) {
            Player target = victim(fight);
            if (target != null && ticks % 10 == 1) {
                boss.getPathfinder().moveTo(target.getLocation(), Math.max(0.1, settings.walkSpeed));
            }
            if (ticks % 7 == 0) footprint(fight, boss);
            if (ticks % 3 == 0) {
                for (Player player : fight.fighters(settings.range)) {
                    player.spawnParticle(Particle.SNOWFLAKE, player.getLocation().add(0, 1.5, 0), 25, 4, 2, 4, 0.12);
                }
            }
            return false;
        }

        if (ticks == hideTicks()) {
            boss.getPathfinder().stopPathfinding();
            Player target = victim(fight);
            Location behind = target == null ? null : behind(target);
            if (behind != null) boss.teleportAsync(behind);
            fight.freeze(true);
            return false;
        }
        if (ticks == hideTicks() + 1) { // the teleport is done by now
            vanish.accept(false);
            fight.animate("strike", Math.max(1, settings.strikeDelayTicks));
            burst(boss);
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_STRAY_AMBIENT, 2f, 0.5f);
            Player target = victim(fight);
            if (target != null) {
                Vector to = target.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
                if (to.lengthSquared() > 0.01) boss.setRotation(boss.getLocation().setDirection(to).getYaw(), 0);
            }
        }
        if (ticks < strikeAt + 1) return false;

        Player target = victim(fight);
        boss.swingMainHand();
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.6f);
        if (target != null && target.getLocation().distanceSquared(boss.getLocation()) <= settings.strikeReach * settings.strikeReach) {
            fight.hurt(target, settings.damage);
            frostbite.add(target, settings.stacks);
        }
        release(fight);
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        vanish.accept(false);
        release(fight);
    }

    private void release(@NotNull BossFight fight) {
        victim = null;
        fight.freeze(false);
        fight.holdTarget(false);
    }

    private int hideTicks() {
        return Math.max(1, settings.durationSeconds) * 20;
    }

    private @Nullable Player victim(@NotNull BossFight fight) {
        UUID id = victim;
        Player player = id == null ? null : Bukkit.getPlayer(id);
        // It may have run far away or into another region, which this thread can't touch.
        return player != null && Bukkit.isOwnedByCurrentRegion(player) && fight.fighters(settings.range + 16).contains(player) ? player : null;
    }

    /** A free spot behind the player, facing them, or null if there's a wall. */
    private static @Nullable Location behind(@NotNull Player player) {
        Vector back = player.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 0.01) back = new Vector(0, 0, 1);
        back.normalize().multiply(-1);
        for (double distance : new double[]{2.5, 2, 1.5}) {
            Location ground = IceFx.ground(player.getLocation().add(back.clone().multiply(distance)), 1, 2);
            if (ground == null || ground.clone().add(0, 2.5, 0).getBlock().isSolid()) continue;
            return ground.setDirection(back.clone().multiply(-1));
        }
        return null;
    }

    private static void burst(@NotNull Mob boss) {
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        middle.getWorld().spawnParticle(Particle.CLOUD, middle, 40, 0.8, 1.5, 0.8, 0.08);
        middle.getWorld().spawnParticle(Particle.SNOWFLAKE, middle, 60, 1, 1.6, 1, 0.15);
        middle.getWorld().playSound(middle, Sound.ENTITY_BREEZE_WIND_BURST, 2f, 0.6f);
    }

    /** A snowy print left and right of its path. */
    private void footprint(@NotNull BossFight fight, @NotNull Mob boss) {
        Location ground = IceFx.ground(boss.getLocation(), 0, 2);
        if (ground == null) return;
        leftFoot = !leftFoot;
        double yaw = Math.toRadians(boss.getLocation().getYaw());
        double side = leftFoot ? 0.4 : -0.4;
        ground.add(Math.cos(yaw) * side, 0.02, Math.sin(yaw) * side);
        ground.getWorld().playSound(ground, Sound.BLOCK_SNOW_STEP, 1.2f, 0.6f);
        ground.getWorld().spawnParticle(Particle.SNOWFLAKE, ground, 4, 0.15, 0.05, 0.15, 0.01);
        if (!fight.settings().visuals().enabled) return;
        BlockDisplay print = fight.spawnTracked(ground, BlockDisplay.class, d -> {
            d.setBlock(Material.SNOW_BLOCK.createBlockData());
            d.setTransformationMatrix(new Matrix4f().rotateY((float) -yaw).scale(0.4f, 0.03f, 0.75f).translate(-0.5f, 0, -0.5f));
        });
        if (print != null) fight.removeLater(print, 60L);
    }
}
