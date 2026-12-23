package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Rushes a player with quick swings, then one heavy swing along a marked strip that can be sidestepped. */
public final class ButchersComboAbility implements BossAbility {

    private static final int MAX_DASH_TICKS = 14;
    /** Players can't be hurt again within 10 ticks, so faster swings would be wasted. */
    private static final int SWING_TICKS = 11;
    private static final double CLOSE = 2.5;

    private enum Phase { DASH, SWINGS, HEAVY }

    private final BossesConfig.ButchersCombo settings;
    private final Frenzy frenzy;
    private @Nullable UUID victim;
    private Phase phase = Phase.DASH;
    private int phaseTicks;
    private int swingsDone;
    /** Where the heavy swing goes. Fixed once he starts it. */
    private Vector heavy = new Vector(1, 0, 0);

    public ButchersComboAbility(@NotNull BossesConfig.ButchersCombo settings, @NotNull Frenzy frenzy) {
        this.settings = settings;
        this.frenzy = frenzy;
    }

    @Override public @NotNull String id() { return "butchers-combo"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Player player = BossMoves.random(fight.fighters(settings.range));
        victim = player == null ? null : player.getUniqueId();
        phase = Phase.DASH;
        phaseTicks = 0;
        swingsDone = 0;
        fight.holdTarget(true);
        fight.animate("dash", 0);
        Mob boss = fight.boss();
        if (boss != null) boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_PIGLIN_BRUTE_ANGRY, 2f, 0.7f);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return end(fight);
        boss.getPathfinder().stopPathfinding();
        phaseTicks++;
        if (phase == Phase.HEAVY) return tickHeavy(fight, boss);

        Player target = BossMoves.find(fight, victim, settings.range + 10);
        if (target == null) return end(fight);
        Vector toward = BossMoves.toward(boss, target.getLocation());
        BossMoves.face(boss, toward);

        if (phase == Phase.DASH) {
            if (toward.length() > CLOSE && phaseTicks <= MAX_DASH_TICKS) {
                BossMoves.push(boss, toward, settings.dashSpeed, 1.5);
                return false;
            }
            phase = Phase.SWINGS;
            phaseTicks = SWING_TICKS; // first swing right away
        }
        if (phaseTicks < SWING_TICKS) return false;
        phaseTicks = 0;
        if (swingsDone >= Math.max(0, settings.swings)) {
            phase = Phase.HEAVY;
            fight.stopAnimation("dash");
            fight.animate("heavy", Math.max(1, settings.heavyWindupTicks));
            heavy = toward.lengthSquared() < 0.01 ? boss.getLocation().getDirection().setY(0).normalize() : toward.normalize();
            boss.setVelocity(new Vector());
            boss.getWorld().playSound(boss.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 1.5f, 0.6f);
            return false;
        }
        swing(fight, boss, toward);
        if (toward.length() > CLOSE) BossMoves.push(boss, toward, 0.7, 1.5); // steps after someone who backs off
        return false;
    }

    private void swing(@NotNull BossFight fight, @NotNull Mob boss, @NotNull Vector facing) {
        // Left and right in turn.
        fight.animate(swingsDone % 2 == 0 ? "combo_a" : "combo_b", 0);
        if (swingsDone++ % 2 == 0) boss.swingMainHand();
        else boss.swingOffHand();
        Location at = boss.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.7f + 0.1f * swingsDone);
        Vector ahead = facing.lengthSquared() < 0.01 ? new Vector() : facing.clone().normalize().multiply(2);
        at.getWorld().spawnParticle(Particle.SWEEP_ATTACK, at.clone().add(ahead).add(0, boss.getHeight() * 0.35, 0), 3, 0.6, 0.3, 0.6, 0);
        for (Player player : fight.fighters(settings.reach)) {
            if (BossMoves.inFront(boss, facing, player)) fight.hurt(player, frenzy.scale(settings.damage));
        }
    }

    private boolean tickHeavy(@NotNull BossFight fight, @NotNull Mob boss) {
        BossMoves.face(boss, heavy);
        Location at = boss.getLocation();
        Vector side = new Vector(-heavy.getZ(), 0, heavy.getX()).multiply(settings.heavyWidth / 2);
        Vector length = heavy.clone().multiply(settings.heavyLength);

        if (phaseTicks < Math.max(1, settings.heavyWindupTicks)) {
            if (phaseTicks % 3 == 1) {
                Location low = at.clone().add(0, 0.15, 0);
                Location left = low.clone().add(side), right = low.clone().subtract(side);
                Fx.line(left, left.clone().add(length), 0.4, Fx.BLOOD);
                Fx.line(right, right.clone().add(length), 0.4, Fx.BLOOD);
                Fx.line(left.clone().add(length), right.clone().add(length), 0.4, Fx.BLOOD);
            }
            return false;
        }

        boss.swingMainHand();
        boss.swingOffHand();
        at.getWorld().playSound(at, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2f, 0.7f);
        for (double d = 1.5; d <= settings.heavyLength; d += 1.5) {
            Location spot = at.clone().add(heavy.clone().multiply(d));
            at.getWorld().spawnParticle(Particle.CRIT, spot.clone().add(0, 0.5, 0), 12, 0.5, 0.3, 0.5, 0.2);
        }
        DisplayFx.debris(fight, at.clone().add(heavy.clone().multiply(settings.heavyLength * 0.6)),
                Material.REDSTONE_BLOCK.createBlockData(), 8, 2);
        for (Player player : fight.fighters(settings.heavyLength + 2)) {
            Vector to = BossMoves.toward(boss, player.getLocation());
            double along = to.dot(heavy);
            double across = Math.abs(to.getX() * -heavy.getZ() + to.getZ() * heavy.getX());
            if (along < -0.5 || along > settings.heavyLength || across > settings.heavyWidth / 2) continue;
            if (Math.abs(player.getY() - at.getY()) > 3) continue;
            fight.hurt(player, frenzy.scale(settings.heavyDamage));
        }
        return end(fight);
    }

    private static boolean end(@NotNull BossFight fight) {
        fight.holdTarget(false);
        fight.stopAnimation("dash");
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        end(fight);
    }
}
