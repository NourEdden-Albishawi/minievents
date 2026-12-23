package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Spins towards the closest player and hits everyone around him. Slower than sprinting, so back off. */
public final class WhirlwindAbility implements BossAbility {

    /** Players can't be hurt again within 10 ticks. */
    private static final int HIT_TICKS = 11;

    private final BossesConfig.Whirlwind settings;
    private final Frenzy frenzy;

    public WhirlwindAbility(@NotNull BossesConfig.Whirlwind settings, @NotNull Frenzy frenzy) {
        this.settings = settings;
        this.frenzy = frenzy;
    }

    @Override public @NotNull String id() { return "whirlwind"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        fight.holdTarget(true);
        fight.animate("whirl", 0);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null || ticks > Math.max(1, settings.durationSeconds * 20)) {
            cancel(fight);
            return true;
        }

        Player closest = null;
        double best = Double.MAX_VALUE;
        for (Player player : fight.fighters(settings.range + 10)) {
            double distance = BossMoves.toward(boss, player.getLocation()).lengthSquared();
            if (distance >= best) continue;
            best = distance;
            closest = player;
        }
        boss.getPathfinder().stopPathfinding();
        if (closest != null) BossMoves.push(boss, BossMoves.toward(boss, closest.getLocation()), settings.speed, 1);

        Location at = boss.getLocation();
        double angle = ticks * 0.9;
        BossMoves.face(boss, new Vector(Math.cos(angle), 0, Math.sin(angle)));
        Location middle = at.clone().add(0, boss.getHeight() * 0.4, 0);
        for (int side = 0; side < 2; side++) {
            double a = angle + Math.PI * side;
            at.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                    middle.clone().add(Math.cos(a) * settings.radius * 0.7, 0, Math.sin(a) * settings.radius * 0.7), 1, 0, 0, 0, 0);
        }
        if (ticks % 3 == 0) Fx.circle(at, settings.radius, Fx.BLOOD);
        if (ticks % 5 == 1) at.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.6f);

        // The first hit comes a moment after the spin starts, so it can be seen coming.
        if (ticks % HIT_TICKS == 0) {
            for (Player player : fight.fighters(settings.radius + 2)) {
                if (BossMoves.toward(boss, player.getLocation()).length() > settings.radius) continue;
                if (Math.abs(player.getY() - at.getY()) > boss.getHeight()) continue;
                fight.hurt(player, frenzy.scale(settings.damage));
            }
        }
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.holdTarget(false);
        fight.stopAnimation("whirl");
    }
}
