package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** On foot: the rider lunges at one player several times, each lunge ending in a long, narrow stab. */
public final class SpearRushAbility implements BossAbility {

    private static final int MAX_LUNGE_TICKS = 12;
    /** Players can't be hurt again within 10 ticks, so faster stabs would be wasted. */
    private static final int MIN_STAB_GAP = 11;

    private final BossesConfig.SpearRush settings;
    private @Nullable UUID victim;
    /** Ticks since this lunge began, pause included. */
    private int lungeTicks;
    private int sinceStab;
    private int stabsDone;

    public SpearRushAbility(@NotNull BossesConfig.SpearRush settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "spear-rush"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.rider() != null && fight.mount() == null && !targets(fight).isEmpty();
    }

    /** Lunging past his leash would only get him teleported back. */
    private @NotNull List<Player> targets(@NotNull BossFight fight) {
        return fight.fighters(settings.range).stream().filter(player -> BossMoves.inLeash(fight, player.getLocation())).toList();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Player target = BossMoves.random(targets(fight));
        victim = target == null ? null : target.getUniqueId();
        lungeTicks = 0;
        sinceStab = MIN_STAB_GAP;
        stabsDone = 0;
        fight.holdTarget(true); // no normal hits in between
        fight.animate(fight.rider(), "lunge", 0);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob rider = fight.rider();
        Player target = BossMoves.find(fight, victim, settings.range + 10);
        if (rider == null || target == null || !BossMoves.inLeash(fight, target.getLocation())) {
            cancel(fight);
            return true;
        }
        rider.getPathfinder().stopPathfinding();
        lungeTicks++;
        sinceStab++;
        Vector toward = BossMoves.toward(rider, target.getLocation());
        BossMoves.face(rider, toward);

        int windup = Math.max(0, settings.windupTicks);
        if (lungeTicks <= windup) return false;
        if (lungeTicks == windup + 1) {
            fight.sound("spear-rush-lunge", rider.getLocation());
            BeastFx.hooves(fight, rider.getLocation(), 5, 1.4);
        }

        double stopAt = Math.max(1.5, settings.reach * 0.6);
        if (toward.length() > stopAt && lungeTicks <= windup + MAX_LUNGE_TICKS) {
            BossMoves.push(rider, toward, settings.lungeSpeed, stopAt - 0.5);
            fight.fx().puff(rider.getLocation().add(0, 0.3, 0), 1, 0.6, 0.45f, BeastFx.DUST, BeastFx.PALE_DUST);
            return false;
        }
        if (sinceStab < MIN_STAB_GAP) return false;
        stab(fight, rider, toward);
        stabsDone++;
        sinceStab = 0;
        lungeTicks = 0;
        if (stabsDone < Math.max(1, settings.stabs)) return false;
        cancel(fight);
        return true;
    }

    /** Hits everyone on the line of the spear. */
    private void stab(@NotNull BossFight fight, @NotNull Mob rider, @NotNull Vector toward) {
        Location at = rider.getLocation();
        Vector facing = toward.lengthSquared() < 0.01 ? at.getDirection().setY(0) : toward.clone();
        facing = facing.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : facing.normalize();
        rider.swingMainHand();
        fight.animate(rider, "stab", 0);
        fight.sound("spear-rush-stab", at, 0.95 + 0.08 * stabsDone);
        BeastFx.thrust(fight, at.clone().add(0, rider.getHeight() * 0.45, 0), facing, settings.reach);
        fight.fx().ring(at, 0.6, 2.4, 5, 0.2f, BeastFx.GREEN);
        for (Player player : fight.fighters(settings.reach + 1)) {
            Vector to = BossMoves.toward(rider, player.getLocation());
            double along = to.dot(facing);
            double across = Math.abs(to.getX() * -facing.getZ() + to.getZ() * facing.getX());
            if (along < -0.5 || along > settings.reach || across > settings.width / 2) continue;
            if (Math.abs(player.getY() - at.getY()) > rider.getHeight()) continue;
            fight.hurt(player, settings.damage);
        }
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.holdTarget(false);
        fight.stopAnimation(fight.rider(), "lunge");
    }
}
