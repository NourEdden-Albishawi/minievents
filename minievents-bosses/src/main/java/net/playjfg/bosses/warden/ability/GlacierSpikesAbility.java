package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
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
        double radius = Math.max(0.5, settings.radius);
        int warning = Math.max(1, settings.warningTicks);
        for (Player player : fight.targets(settings.range)) {
            Location spot = Ground.at(player.getLocation(), 1, 6);
            if (spot == null) continue;
            spots.add(spot);
            // The inner ring closes in on the eruption, and the ground freezes already.
            fight.marks().circle(spot, radius, warning, IceFx.MARK);
            fight.marks().closing(spot, radius, warning, IceFx.MARK);
            fight.ground().cover(spot, radius, warning + 20, 9, IceFx.SNOW, IceFx.PACKED);
            fight.sound("glacier-spikes-mark", spot);
        }
        if (!spots.isEmpty()) fight.animate("spikes", settings.warningTicks);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        if (spots.isEmpty()) return true;
        double radius = Math.max(0.5, settings.radius);

        if (ticks < settings.warningTicks) {
            if (ticks % 6 == 3) {
                for (Location spot : spots) fight.ground().shake(spot, radius * 0.8, 0.12, 3);
            }
            return false;
        }

        for (Location spot : spots) erupt(fight, spot, radius);
        for (Player player : fight.fighters(settings.range + radius + 16)) {
            if (!isInside(player, radius)) continue;
            fight.hurt(player, settings.damage);
            frostbite.add(player, settings.stacks);
            if (settings.knockup > 0) player.setVelocity(player.getVelocity().setY(settings.knockup));
        }
        return true;
    }

    /** One of the circles is enough. */
    private boolean isInside(@NotNull Player player, double radius) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        for (Location spot : spots) {
            double dx = x - spot.getX(), dz = z - spot.getZ(), dy = y - spot.getY();
            if (dx * dx + dz * dz <= radius * radius && dy > -1.5 && dy < 2.5) return player.getWorld().equals(spot.getWorld());
        }
        return false;
    }

    private static void erupt(@NotNull BossFight fight, @NotNull Location spot, double radius) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        fight.sound("glacier-spikes-hit", spot);
        IceFx.crystal(fight, spot, 3.6, 0.9, 14);
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * 2 / 6 * i + random.nextDouble(-0.3, 0.3);
            double distance = radius * random.nextDouble(0.45, 0.9);
            IceFx.crystal(fight, spot.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), random.nextDouble(1.2, 2.4), 0.55, 11);
        }
        IceFx.shatter(fight, spot.clone().add(0, 0.8, 0), 8, radius);
        fight.fx().puff(spot.clone().add(0, 0.5, 0), 5, radius * 0.6, 0.5f, IceFx.SNOW);
    }
}
