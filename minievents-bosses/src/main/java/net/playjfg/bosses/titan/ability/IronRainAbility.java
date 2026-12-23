package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Part of the Shattered Core: anvils fall on every player's spot over and over. A red circle shows
 * where each one will land. The anvils are display entities, so nothing is ever placed in the world.
 */
public final class IronRainAbility implements BossAbility {

    private static final int FALL_TICKS = 8;
    private static final Particle.DustOptions WARNING = new Particle.DustOptions(Color.fromRGB(0xE02424), 1.0f);

    private final BossesConfig.IronRain settings;
    private final List<Strike> strikes = new ArrayList<>();

    private static final class Strike {
        final Location target;
        final int landsAt;
        @Nullable BlockDisplay anvil;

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
            for (Player player : fight.fighters(settings.radius)) {
                strikes.add(new Strike(player.getLocation(), ticks + warning));
            }
        }

        Iterator<Strike> it = strikes.iterator();
        while (it.hasNext()) {
            Strike strike = it.next();
            if (ticks % 2 == 0) circle(strike.target, Math.max(0.5, settings.hitRadius));
            if (ticks == strike.landsAt - FALL_TICKS) strike.anvil = drop(fight, strike.target);
            if (ticks >= strike.landsAt) {
                impact(fight, strike);
                it.remove();
            }
        }

        return ticks > duration && strikes.isEmpty();
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        for (Strike strike : strikes) {
            if (strike.anvil != null) fight.removeLater(strike.anvil, 0);
        }
        strikes.clear();
    }

    private @Nullable BlockDisplay drop(@NotNull BossFight fight, @NotNull Location target) {
        float height = (float) Math.max(2, settings.dropHeight);
        // A block display's origin is its corner, so shift by half a block to center it on the target.
        Location corner = new Location(target.getWorld(), target.getX() - 0.5, target.getY(), target.getZ() - 0.5);
        BlockDisplay anvil = fight.spawnTracked(corner, BlockDisplay.class, d -> {
            d.setBlock(Material.ANVIL.createBlockData());
            d.setTransformation(at(height));
        });
        if (anvil == null) return null;
        anvil.getScheduler().runDelayed(fight.plugin(), t -> {
            anvil.setInterpolationDelay(0);
            anvil.setInterpolationDuration(FALL_TICKS - 1);
            anvil.setTransformation(at(0));
        }, null, 1L);
        return anvil;
    }

    private void impact(@NotNull BossFight fight, @NotNull Strike strike) {
        Location at = strike.target;
        at.getWorld().playSound(at, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.8f);
        at.getWorld().spawnParticle(Particle.BLOCK, at, 20, 0.6, 0.1, 0.6, Material.ANVIL.createBlockData());
        if (strike.anvil != null) fight.removeLater(strike.anvil, 4);
        DisplayFx.debris(fight, at, Material.ANVIL.createBlockData(), 4, 1.5);

        double radius = Math.max(0.5, settings.hitRadius);
        for (Player player : fight.fighters(settings.radius + radius + 4)) {
            Location feet = player.getLocation();
            if (!feet.getWorld().equals(at.getWorld()) || Math.abs(feet.getY() - at.getY()) > 2.5) continue;
            double dx = feet.getX() - at.getX(), dz = feet.getZ() - at.getZ();
            if (dx * dx + dz * dz <= radius * radius) fight.hurt(player, settings.damage);
        }
    }

    private static void circle(@NotNull Location center, double radius) {
        int points = Math.max(8, (int) (radius * 10));
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2 / points) * i;
            center.getWorld().spawnParticle(Particle.DUST,
                    center.clone().add(Math.cos(angle) * radius, 0.1, Math.sin(angle) * radius), 1, 0, 0, 0, 0, WARNING);
        }
    }

    private static @NotNull Transformation at(float y) {
        return new Transformation(new Vector3f(0, y, 0), new AxisAngle4f(), new Vector3f(1, 1, 1), new AxisAngle4f());
    }
}
