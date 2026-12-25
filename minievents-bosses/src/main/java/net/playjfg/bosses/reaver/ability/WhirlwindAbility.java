package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Spins towards the closest player and hits everyone around him. Slower than sprinting, so back off. */
public final class WhirlwindAbility implements BossAbility {

    /** Players can't be hurt again within 10 ticks. */
    private static final int HIT_TICKS = 11;

    private final BossesConfig.Whirlwind settings;
    private final Frenzy frenzy;
    /** The storm around him: one ring over the other, wider at the top. */
    private final List<Orbit> storm = new ArrayList<>();
    private @Nullable Orbit circle;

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
        Mob boss = fight.boss();
        if (boss == null) return;
        Location at = boss.getLocation();
        circle = Orbit.circle(fight.fx(), at, settings.radius, BloodFx.MARK);
        storm.add(new Orbit(fight.fx(), at, BloodFx.DARK, 5, 1.1f, 0.12f, 0.35f));
        storm.add(new Orbit(fight.fx(), at, BloodFx.GLASS, 6, 1.5f, 0.1f, 0.5f));
        storm.add(new Orbit(fight.fx(), at, BloodFx.GLOW, 5, 1.3f, 0.08f, 0.25f));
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
        double angle = ticks * 0.7; // about 40 degrees. The 3D model can't show more than 45 in a tick
        BossMoves.face(boss, new Vector(Math.cos(angle), 0, Math.sin(angle)));
        int every = fight.isCrowded() ? 2 : 1; // half as fast in a crowd, because every step is sent to everyone
        for (int i = 0; i < storm.size() && ticks % every == 0; i++) {
            double high = boss.getHeight() * (0.15 + 0.28 * i) + 0.15 * Math.sin(ticks * 0.3 + i * 2);
            storm.get(i).update(at, ticks * (0.75 - 0.12 * i) / every, settings.radius * (0.55 + 0.18 * i), high, every);
        }
        Orbit ring = circle;
        if (ring != null && ticks % 2 == 0) ring.update(at, ticks * 0.08, settings.radius, 0.1, 2);
        if (ticks % 8 == 1) fight.sound("whirlwind-spin", at, 0.9 + 0.02 * (ticks % 24));
        if (ticks % 6 == 0) {
            // What lies around is thrown away from him.
            fight.fx().burst(at.clone().add(0, 0.4, 0), 3, settings.radius + 1.5, 1.5, Look.ground(at), BloodFx.DARK, BloodFx.BLOOD);
            fight.ground().shake(at, settings.radius, 0.3, 4);
        }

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
        for (Orbit ring : storm) ring.remove();
        storm.clear();
        Orbit ring = circle;
        circle = null;
        if (ring != null) ring.remove();
        fight.holdTarget(false);
        fight.stopAnimation("whirl");
    }
}
