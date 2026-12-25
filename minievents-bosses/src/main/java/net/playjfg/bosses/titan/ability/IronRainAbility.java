package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Part of the Shattered Core: anvils fall on every player's spot over and over. A red circle shows
 * where each one will land. The anvils are display entities, so nothing is ever placed in the world.
 */
public final class IronRainAbility implements BossAbility {

    private static final int FALL_TICKS = 8;
    private static final Look ANVIL = Look.of(Material.ANVIL);

    private final BossesConfig.IronRain settings;
    private final List<Strike> strikes = new ArrayList<>();

    private static final class Strike {
        final Location target;
        final int landsAt;
        @Nullable Piece anvil;

        Strike(Location target, int landsAt) {
            this.target = target;
            this.landsAt = landsAt;
        }
    }

    public IronRainAbility(@NotNull BossesConfig.IronRain settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "iron-rain"; }
    @Override public boolean enabled() { return true; }
    @Override public int cooldownSeconds() { return 0; }
    @Override public @Nullable String message() { return null; }

    @Override
    public void start(@NotNull BossFight fight) {
        strikes.clear();
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        int duration = Math.max(1, settings.durationSeconds) * 20;
        int warning = Math.max(FALL_TICKS + 1, settings.warningTicks);
        int interval = Math.max(5, settings.intervalTicks);

        if (ticks <= duration && (ticks - 1) % interval == 0) {
            for (Player player : fight.targets(settings.radius)) {
                Location target = player.getLocation();
                strikes.add(new Strike(target, ticks + warning));
                fight.marks().circle(target, Math.max(0.5, settings.hitRadius), warning, TitaniumFx.WARNING);
                fight.marks().spot(target, (float) Math.max(0.5, settings.hitRadius), warning, TitaniumFx.WARNING);
            }
        }

        List<Player> near = null; // for all that land now
        Iterator<Strike> it = strikes.iterator();
        while (it.hasNext()) {
            Strike strike = it.next();
            if (ticks == strike.landsAt - FALL_TICKS) strike.anvil = drop(fight, strike.target);
            if (ticks >= strike.landsAt) {
                if (near == null) near = fight.fighters(settings.radius + Math.max(0.5, settings.hitRadius) + 4);
                impact(fight, strike, near);
                it.remove();
            }
        }

        return ticks > duration && strikes.isEmpty();
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        for (Strike strike : strikes) {
            if (strike.anvil != null) strike.anvil.remove();
        }
        strikes.clear();
    }

    /** It turns while it falls, and stays in the ground for a moment. */
    private @NotNull Piece drop(@NotNull BossFight fight, @NotNull Location target) {
        Quaternionf turn = Pose.turned(), landed = new Quaternionf().rotationXYZ(0.2f, 0, 0.15f).mul(turn);
        Piece anvil = fight.fx().sign(target, ANVIL, at((float) Math.max(2, settings.dropHeight), new Quaternionf().rotationXYZ(1.2f, 0, 0.8f).mul(turn)));
        anvil.to(FALL_TICKS - 1, at(-0.1f, landed)).rest(12).to(6, at(-1.3f, landed)).gone();
        return anvil;
    }

    private void impact(@NotNull BossFight fight, @NotNull Strike strike, @NotNull List<Player> near) {
        Location at = strike.target;
        double radius = Math.max(0.5, settings.hitRadius);
        fight.sound("iron-rain-hit", at);
        fight.fx().burst(at.clone().add(0, 0.2, 0), 6, 1.8, Look.ground(at), TitaniumFx.PLATE);
        fight.ground().cracks(at, 4, radius + 0.4, 18, TitaniumFx.CRACK, null);
        fight.ground().shake(at, radius + 0.5, 0.45, 6);
        for (Player player : near) {
            double dx = player.getX() - at.getX(), dz = player.getZ() - at.getZ();
            if (dx * dx + dz * dz > radius * radius || Math.abs(player.getY() - at.getY()) > 2.5) continue;
            // An anvil just before this one may have changed that.
            if (player.getWorld().equals(at.getWorld()) && BossFight.canFight(player)) fight.hurt(player, settings.damage);
        }
    }

    private static @NotNull Transformation at(float up, @NotNull Quaternionf turn) {
        return Pose.block(0, up + 0.5f, 0, 1.15f, 1.15f, 1.15f, turn);
    }
}
