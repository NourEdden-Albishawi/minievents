package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Marks the ground under every nearby player. A moment later ice erupts there, so keep moving. */
public final class GlacierSpikesAbility implements BossAbility {

    private final BossesConfig.GlacierSpikes settings;
    private final Frostbite frostbite;
    private final List<Location> spots = new ArrayList<>();

    public GlacierSpikesAbility(@NotNull BossesConfig.GlacierSpikes settings, @NotNull Frostbite frostbite) {
        this.settings = settings;
        this.frostbite = frostbite;
    }

    @Override public @NotNull String id() { return "glacier-spikes"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        spots.clear();
        for (Player player : fight.fighters(settings.range)) {
            Location spot = IceFx.ground(player.getLocation(), 1, 6);
            if (spot == null) continue;
            spots.add(spot);
            spot.getWorld().playSound(spot, Sound.BLOCK_POWDER_SNOW_BREAK, 1.5f, 0.5f);
        }
        if (!spots.isEmpty()) fight.animate("spikes", settings.warningTicks);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        if (spots.isEmpty()) return true;
        double radius = Math.max(0.5, settings.radius);

        if (ticks < settings.warningTicks) {
            if (ticks % 3 == 1) {
                // The inner ring closes in on the eruption.
                double left = 1 - (double) ticks / settings.warningTicks;
                for (Location spot : spots) {
                    IceFx.circle(spot, radius);
                    if (left > 0.1) IceFx.circle(spot, radius * left);
                }
            }
            return false;
        }

        for (Location spot : spots) erupt(fight, spot, radius);
        for (Player player : fight.fighters(settings.range + radius + 16)) {
            if (spots.stream().noneMatch(spot -> inside(player, spot, radius))) continue;
            fight.hurt(player, settings.damage);
            frostbite.add(player, settings.stacks);
            if (settings.knockup > 0) player.setVelocity(player.getVelocity().setY(settings.knockup));
        }
        return true;
    }

    private static boolean inside(@NotNull Player player, @NotNull Location spot, double radius) {
        if (!player.getWorld().equals(spot.getWorld())) return false;
        double dx = player.getX() - spot.getX(), dz = player.getZ() - spot.getZ(), dy = player.getY() - spot.getY();
        return dx * dx + dz * dz <= radius * radius && dy > -1.5 && dy < 2.5;
    }

    private static void erupt(@NotNull BossFight fight, @NotNull Location spot, double radius) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        IceFx.spike(fight, spot, 3.2f, 0.8f);
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * 2 / 6 * i + random.nextDouble(-0.3, 0.3);
            double distance = radius * random.nextDouble(0.45, 0.9);
            IceFx.spike(fight, spot.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance),
                    (float) random.nextDouble(1.2, 2.4), 0.5f);
        }
        spot.getWorld().spawnParticle(Particle.SNOWFLAKE, spot.clone().add(0, 1, 0), 30, radius / 2, 0.8, radius / 2, 0.08);
        spot.getWorld().playSound(spot, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.6f);
        spot.getWorld().playSound(spot, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.2f, 0.6f);
    }
}
