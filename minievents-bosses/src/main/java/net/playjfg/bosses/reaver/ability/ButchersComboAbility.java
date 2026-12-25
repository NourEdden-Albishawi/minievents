package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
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
    @Override public @NotNull String sound() { return "butchers-combo-dash"; }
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
                fight.ground().cover(boss.getLocation(), 1, 24, 3, BloodFx.BLOOD, BloodFx.DARK);
                fight.fx().burst(boss.getLocation().add(0, 0.3, 0), 2, 1, 0.8, BloodFx.BLOOD, Look.ground(boss.getLocation()));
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
            fight.sound("butchers-combo-heavy", boss.getLocation());
            markStrip(fight, boss.getLocation());
            return false;
        }
        swing(fight, boss, toward);
        if (toward.length() > CLOSE) BossMoves.push(boss, toward, 0.7, 1.5); // steps after someone who backs off
        return false;
    }

    private void swing(@NotNull BossFight fight, @NotNull Mob boss, @NotNull Vector facing) {
        // "Chop! Chop! Chop!", in time with the swings.
        if (swingsDone == 0) fight.sound("butchers-combo");
        // Left and right in turn.
        boolean right = swingsDone % 2 == 0;
        fight.animate(right ? "combo_a" : "combo_b", 0);
        if (swingsDone++ % 2 == 0) boss.swingMainHand();
        else boss.swingOffHand();
        Location at = boss.getLocation();
        fight.sound("butchers-combo-swing", at, 0.9 + 0.08 * swingsDone);
        fight.fx().slash(at.clone().add(0, boss.getHeight() * 0.42, 0), facing.lengthSquared() < 0.01 ? at.getDirection() : facing,
                settings.reach * 0.8, right ? 0.6 : -0.6, !right, right ? BloodFx.GLOW : BloodFx.GLASS);
        for (Player player : fight.fighters(settings.reach)) {
            if (BossMoves.inFront(boss, facing, player)) fight.hurt(player, frenzy.scale(settings.damage));
        }
    }

    private boolean tickHeavy(@NotNull BossFight fight, @NotNull Mob boss) {
        BossMoves.face(boss, heavy);
        Location at = boss.getLocation();
        if (phaseTicks < Math.max(1, settings.heavyWindupTicks)) return false;

        boss.swingMainHand();
        boss.swingOffHand();
        showHeavy(fight, at, boss.getHeight());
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

    /** The strip where the heavy swing goes, with arrows that run along it. */
    private void markStrip(@NotNull BossFight fight, @NotNull Location at) {
        Vector side = new Vector(-heavy.getZ(), 0, heavy.getX()).multiply(settings.heavyWidth / 2);
        int ticks = Math.max(1, settings.heavyWindupTicks);
        List<Location> edge = new ArrayList<>();
        for (double d = 0; d <= settings.heavyLength; d++) edge.add(along(at, d).add(side));
        side.multiply(-1);
        for (double d = Math.floor(settings.heavyLength); d >= 0; d--) edge.add(along(at, d).add(side));
        fight.marks().line(edge, ticks, 0.16f, BloodFx.MARK);
        List<Location> middle = new ArrayList<>();
        for (double d = 1; d <= settings.heavyLength; d++) middle.add(along(at, d));
        if (middle.size() > 2) fight.marks().arrows(middle, 2, ticks, (float) settings.heavyWidth * 0.5f, BloodFx.MARK);
    }

    /** So far down the strip, on the ground. */
    private @NotNull Location along(@NotNull Location at, double distance) {
        Location spot = at.clone().add(heavy.clone().multiply(distance)), ground = Ground.at(spot, 2, 3);
        if (ground != null) spot.setY(ground.getY());
        return spot;
    }

    /** Both axes come down, and blood shoots out of the ground all along the strip. */
    private void showHeavy(@NotNull BossFight fight, @NotNull Location at, double height) {
        fight.sound("butchers-combo-hit", along(at, settings.heavyLength / 2));
        fight.fx().slash(at.clone().add(0, height * 0.4, 0), heavy, settings.heavyLength * 0.6, 1.35, false, BloodFx.GLOW);
        for (double d = 1; d <= settings.heavyLength; d++) {
            Location spot = along(at, d);
            fight.ground().spike(spot, (float) (1 + 0.16 * d), 0.6f, 0.4, (int) (d * 0.7), 10, BloodFx.DARK, BloodFx.THICK, BloodFx.BLOOD);
            if ((int) d % 3 == 2) fight.ground().shake(spot, settings.heavyWidth * 0.8, 0.6, 6);
        }
        BloodFx.splash(fight, along(at, settings.heavyLength * 0.7).add(0, 0.4, 0), 12, 3);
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
