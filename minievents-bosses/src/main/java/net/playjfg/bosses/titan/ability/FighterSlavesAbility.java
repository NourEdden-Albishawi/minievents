package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.titan.TitanEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.IronGolem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** Spawns iron golems around the boss that hunt nearby players. Never more than max-alive at once. */
public final class FighterSlavesAbility implements TitanAbility {

    private final BossesConfig.FighterSlaves settings;

    public FighterSlavesAbility(@NotNull BossesConfig.FighterSlaves settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "fighter-slaves"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull TitanEvent fight) {
        return fight.aliveMinions() < Math.max(1, settings.maxAlive);
    }

    @Override
    public void start(@NotNull TitanEvent fight) {
        IronGolem boss = fight.boss();
        if (boss == null) return;

        int min = Math.max(1, settings.minCount);
        int max = Math.max(min, settings.maxCount);
        int wanted = ThreadLocalRandom.current().nextInt(min, max + 1);
        int count = Math.min(wanted, Math.max(0, settings.maxAlive - fight.aliveMinions()));

        Location center = boss.getLocation();
        center.getWorld().playSound(center, Sound.ENTITY_IRON_GOLEM_REPAIR, 2f, 0.5f);
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 / count) * i;
            Location at = center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius);
            if (!Bukkit.isOwnedByCurrentRegion(at)) continue;
            at.setY(at.getWorld().getHighestBlockYAt(at) + 1);
            if (Math.abs(at.getY() - center.getY()) > 6) at.setY(center.getY()); // don't spawn on a roof far above

            IronGolem minion = fight.spawnTracked(at, IronGolem.class, golem -> {
                golem.setPlayerCreated(false);
                TitanEvent.setAttribute(golem, Attribute.MAX_HEALTH, Math.max(1, settings.health));
                golem.setHealth(Math.max(1, settings.health));
                TitanEvent.setAttribute(golem, Attribute.ATTACK_DAMAGE, settings.attackDamage);
                TitanEvent.setAttribute(golem, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 4));
            });
            if (minion == null) continue;
            fight.addMinion(minion);
            at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 15, 0.4, 0.8, 0.4, 0.02);
        }
    }

    @Override
    public boolean tick(@NotNull TitanEvent fight, int ticks) {
        return true; // instant
    }
}
