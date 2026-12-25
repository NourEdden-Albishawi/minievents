package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.reaver.PiglinGear;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PigZombie;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Calls fast, weak zombified piglins that hunt nearby players. Their hits don't feed his Frenzy. */
public final class BloodThrallsAbility implements BossAbility {

    /** The color of the glowing parts of the Blood Reaver's and his thralls' 3D models. */
    public static final Color GLOW = Color.fromRGB(0xD8261C);

    private final BossesConfig.BloodThralls settings;
    private final String nameTag;

    public BloodThrallsAbility(@NotNull BossesConfig.BloodThralls settings, @NotNull String nameTag) {
        this.settings = settings;
        this.nameTag = nameTag;
    }

    @Override public @NotNull String id() { return "blood-thralls"; }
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
        int count = Math.min(Math.max(1, settings.count), Math.max(0, Math.max(1, settings.maxAlive) - fight.aliveMinions()));
        fight.animate("summon", 0);
        Location center = boss.getLocation();
        BloodFx.veins(fight, center, 6, settings.spawnRadius + 1, 30);

        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 / count * i;
            Location at = Ground.at(center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius), 3, 5);
            if (at == null) at = center.clone(); // a wall or a drop there

            PigZombie thrall = fight.spawnTracked(at, PigZombie.class, piglin -> {
                PiglinGear.setUp(piglin);
                BossFight.setAttribute(piglin, Attribute.MAX_HEALTH, Math.max(1, settings.health));
                piglin.setHealth(Math.max(1, settings.health));
                BossFight.setAttribute(piglin, Attribute.ATTACK_DAMAGE, settings.attackDamage);
                BossFight.setAttribute(piglin, Attribute.MOVEMENT_SPEED, settings.movementSpeed);
                BossFight.setAttribute(piglin, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 4));
                BossFight.setHealthName(piglin, nameTag);
            });
            if (thrall == null) continue;
            PiglinGear.arm(thrall, settings.weapon);
            fight.addMinion(thrall, "blood_thrall", GLOW);
            // They climb out of a pool of blood.
            fight.ground().cover(at, 1.9, 44, 9, BloodFx.BLOOD, BloodFx.BLOOD, BloodFx.DARK);
            BloodFx.spikes(fight, at, 0.8, 1.9, 4, 1.2);
            fight.fx().burst(at.clone().add(0, 0.6, 0), 7, 1.8, BloodFx.BLOOD, BloodFx.DARK);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
