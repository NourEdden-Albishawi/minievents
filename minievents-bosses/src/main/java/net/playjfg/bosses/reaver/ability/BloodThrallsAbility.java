package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.reaver.PiglinGear;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
        center.getWorld().playSound(center, Sound.ENTITY_ZOMBIFIED_PIGLIN_ANGRY, 2f, 0.5f);

        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 / count * i;
            Location at = Fx.ground(center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius), 3, 5);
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
            at.getWorld().spawnParticle(Particle.DUST, at.clone().add(0, 1, 0), 25, 0.4, 0.8, 0.4, 0, Fx.BLOOD);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
