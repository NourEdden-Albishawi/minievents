package net.playjfg.bosses.beastmaster.ability;

import com.destroystokyo.paper.entity.ai.GoalType;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Fx;
import org.bukkit.Color;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Wolf;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The rider whistles for a pack of war wolves that hunt nearby players. */
public final class WolfPackAbility implements BossAbility {

    /** The color of the glowing parts of the beast's and the wolves' 3D models. */
    public static final Color BEAST_GLOW = Color.fromRGB(0xFFB52E);

    private final BossesConfig.WolfPack settings;
    private final String nameTag;

    public WolfPackAbility(@NotNull BossesConfig.WolfPack settings, @NotNull String nameTag) {
        this.settings = settings;
        this.nameTag = nameTag;
    }

    @Override public @NotNull String id() { return "wolf-pack"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.rider() != null && fight.aliveMinions() < Math.max(1, settings.maxAlive);
    }

    @Override
    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists on 26.3+ servers
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        int count = Math.min(Math.max(1, settings.count), Math.max(1, settings.maxAlive) - fight.aliveMinions());
        fight.animate(fight.rider(), "whistle", 0);
        Location center = boss.getLocation();
        center.getWorld().playSound(center, Sound.ITEM_GOAT_HORN_SOUND_2, 2f, 1.2f);
        center.getWorld().playSound(center, Sound.ENTITY_WOLF_GROWL, 2f, 0.7f);

        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 / count * i;
            Location at = Fx.ground(center.clone().add(Math.cos(angle) * settings.spawnRadius, 0, Math.sin(angle) * settings.spawnRadius), 3, 5);
            if (at == null) at = center.clone(); // a wall or a drop there

            Wolf wolf = fight.spawnTracked(at, Wolf.class, w -> {
                w.setRemoveWhenFarAway(false);
                w.setAdult();
                w.setAngry(true);
                BossFight.setAttribute(w, Attribute.SCALE, Math.clamp(settings.scale, 0.1, 10));
                BossFight.setAttribute(w, Attribute.MAX_HEALTH, Math.max(1, settings.health));
                w.setHealth(Math.max(1, settings.health));
                BossFight.setAttribute(w, Attribute.ATTACK_DAMAGE, settings.attackDamage);
                BossFight.setAttribute(w, Attribute.MOVEMENT_SPEED, settings.movementSpeed);
                BossFight.setAttribute(w, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 4));
                BossFight.setHealthName(w, nameTag);
            });
            if (wolf == null) continue;
            Bukkit.getMobGoals().removeAllGoals(wolf, GoalType.TARGET); // the fight picks targets instead
            fight.addMinion(wolf, "war_wolf", BEAST_GLOW);
            at.getWorld().spawnParticle(Particle.CLOUD, at.clone().add(0, 0.5, 0), 12, 0.4, 0.4, 0.4, 0.02);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        return true; // instant
    }
}
