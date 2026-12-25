package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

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
        burst(fight, boss);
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
                for (Player player : fight.targets(settings.range)) IceFx.gust(fight, player.getLocation(), 3, 4.5);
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
            burst(fight, boss);
            fight.sound("whiteout-back", boss.getLocation());
            Player target = victim(fight);
            if (target != null) {
                Vector to = target.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
                if (to.lengthSquared() > 0.01) boss.setRotation(boss.getLocation().setDirection(to).getYaw(), 0);
            }
        }
        if (ticks < strikeAt + 1) return false;

        Player target = victim(fight);
        boss.swingMainHand();
        Vector facing = boss.getLocation().getDirection().setY(0);
        fight.sound("whiteout-strike", boss.getLocation());
        fight.fx().slash(boss.getLocation().add(0, boss.getHeight() * 0.5, 0), facing, settings.strikeReach * 0.8, 1.1, false, IceFx.WHITE);
        fight.ground().spikes(boss.getLocation().add(facing.multiply(2)), 0, 2, 5, 1.6, 12, IceFx.PACKED, IceFx.BLUE);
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
            Location ground = Ground.at(player.getLocation().add(back.clone().multiply(distance)), 1, 2);
            if (ground == null || ground.clone().add(0, 2.5, 0).getBlock().isSolid()) continue;
            return ground.setDirection(back.clone().multiply(-1));
        }
        return null;
    }

    /** A cloud of snow, and he's gone. Or there again. */
    private static void burst(@NotNull BossFight fight, @NotNull Mob boss) {
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        fight.fx().puff(middle.clone().subtract(0, 1, 0), 18, 3, 1.3f, IceFx.SNOW, IceFx.SNOW, IceFx.ICE);
        fight.fx().sparks(middle, 10, 3.5, IceFx.WHITE, IceFx.LIGHT);
        fight.fx().ring(boss.getLocation(), 0.8, 5, 8, 0.4f, IceFx.WHITE);
    }

    /** A snowy print left and right of its path. */
    private void footprint(@NotNull BossFight fight, @NotNull Mob boss) {
        Location ground = Ground.at(boss.getLocation(), 0, 2);
        if (ground == null) return;
        leftFoot = !leftFoot;
        double yaw = Math.toRadians(boss.getLocation().getYaw());
        double side = leftFoot ? 0.4 : -0.4;
        ground.add(Math.cos(yaw) * side, 0.02, Math.sin(yaw) * side);
        fight.sound("step", ground);
        // The only thing that gives him away, so it's always there.
        Quaternionf turn = new Quaternionf().rotationY((float) -yaw);
        fight.fx().sign(ground, IceFx.SNOW, Pose.standing(0, 0, 0, 0.4f, 0.03f, 0.75f, turn))
                .rest(50).to(8, Pose.standing(0, -0.04f, 0, 0.4f, 0.03f, 0.75f, turn)).gone();
        fight.fx().puff(ground, 2, 0.4, 0.25f, IceFx.SNOW);
    }
}
