package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** Spawns iron golems around the boss that hunt nearby players. Never more than max-alive at once. */
public final class FighterSlavesAbility implements BossAbility {

    private final BossesConfig.FighterSlaves settings;
    private final String nameTag;

    public FighterSlavesAbility(@NotNull BossesConfig.FighterSlaves settings, @NotNull String nameTag) {
        this.settings = settings;
        this.nameTag = nameTag;
    }

    @Override public @NotNull String id() { return "fighter-slaves"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.aliveMinions() < Math.max(1, settings.maxAlive);
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;

        int min = Math.max(1, settings.minCount);
        int max = Math.max(min, settings.maxCount);
        int wanted = ThreadLocalRandom.current().nextInt(min, max + 1);
        int count = Math.min(wanted, Math.max(0, settings.maxAlive - fight.aliveMinions()));

        Location center = boss.getLocation();
        fight.animate("summon", 0);
        center.getWorld().playSound(center, Sound.ENTITY_IRON_GOLEM_REPAIR, 2f, 0.5f);
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 / count) * i;
            Location at = center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius);
            if (!Bukkit.isOwnedByCurrentRegion(at)) continue;
            at.setY(at.getWorld().getHighestBlockYAt(at) + 1);
            if (Math.abs(at.getY() - center.getY()) > 6) at.setY(center.getY()); // don't spawn on a roof far above

            IronGolem minion = fight.spawnTracked(at, IronGolem.class, golem -> {
                golem.setPlayerCreated(false);
                BossFight.setAttribute(golem, Attribute.MAX_HEALTH, Math.max(1, settings.health));
                golem.setHealth(Math.max(1, settings.health));
                BossFight.setAttribute(golem, Attribute.ATTACK_DAMAGE, settings.attackDamage);
                BossFight.setAttribute(golem, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 4));
                BossFight.setHealthName(golem, nameTag);
            });
            if (minion == null) continue;
            fight.addMinion(minion, "fighter_slave", Color.fromRGB(0xFFA63D));
            at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 15, 0.4, 0.8, 0.4, 0.02);
            DisplayFx.debris(fight, at, Material.IRON_BLOCK.createBlockData(), 5, 1.5);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
