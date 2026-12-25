package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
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
        Look fire = Look.bright(Material.ORANGE_CONCRETE);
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
            // They break out of the ground, hot from the forge.
            fight.ground().cracks(at, 5, 2, 36, TitaniumFx.CRACK, fire);
            fight.fx().burst(at.clone().add(0, 0.3, 0), 7, 1.8, 2, Look.ground(at), TitaniumFx.IRON);
            fight.fx().puff(at.clone().add(0, 0.8, 0), 6, 1, 0.6f, Look.of(Material.GRAY_CONCRETE_POWDER), Look.of(Material.LIGHT_GRAY_CONCRETE_POWDER));
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
