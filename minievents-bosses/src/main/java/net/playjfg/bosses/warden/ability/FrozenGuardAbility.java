package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.warden.StrayGear;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Stray;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Raises strays around the boss that hunt nearby players. Their hits add Frostbite too. */
public final class FrozenGuardAbility implements BossAbility {

    /** The color of the glowing parts of the Frost Warden's and his guards' 3D models. */
    public static final Color GLOW = Color.fromRGB(0x7FE9FF);

    private final BossesConfig.FrozenGuard settings;
    private final String nameTag;

    public FrozenGuardAbility(@NotNull BossesConfig.FrozenGuard settings, @NotNull String nameTag) {
        this.settings = settings;
        this.nameTag = nameTag;
    }

    @Override public @NotNull String id() { return "frozen-guard"; }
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
        if (boss.hasAI()) fight.animate("summon", 0); // not while he's sealed in ice
        Location center = boss.getLocation();

        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 / count * i;
            Location at = Ground.at(center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius), 3, 5);
            if (at == null) at = center.clone(); // a wall or a drop there

            Stray guard = fight.spawnTracked(at, Stray.class, stray -> {
                StrayGear.setUp(stray);
                BossFight.setAttribute(stray, Attribute.MAX_HEALTH, Math.max(1, settings.health));
                stray.setHealth(Math.max(1, settings.health));
                BossFight.setAttribute(stray, Attribute.ATTACK_DAMAGE, settings.attackDamage);
                BossFight.setAttribute(stray, Attribute.MOVEMENT_SPEED, settings.movementSpeed);
                BossFight.setAttribute(stray, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 4));
                BossFight.setHealthName(stray, nameTag);
            });
            if (guard == null) continue;
            StrayGear.arm(guard, settings.weapon);
            fight.addMinion(guard, "frozen_guard", GLOW);
            // They step out of a crystal.
            IceFx.crystal(fight, at, 2.6, 1.1, 4);
            fight.ground().spikes(at, 0.8, 1.8, 4, 1.1, 22, IceFx.PACKED, IceFx.BLUE);
            fight.ground().cover(at, 1.8, 40, 7, IceFx.SNOW, IceFx.PACKED);
            IceFx.shatter(fight, at.clone().add(0, 1, 0), 6, 1.8);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
