package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Fx;
import org.bukkit.EntityEffect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleUnaryOperator;

/** The beast roars and blows everyone close to it away. */
public final class RoarAbility implements BossAbility {

    private final BossesConfig.Roar settings;
    /** Adds the Rabid bonus. */
    private final DoubleUnaryOperator beastDamage;

    public RoarAbility(@NotNull BossesConfig.Roar settings, @NotNull DoubleUnaryOperator beastDamage) {
        this.settings = settings;
        this.beastDamage = beastDamage;
    }

    @Override public @NotNull String id() { return "roar"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    /** Only when someone is close enough to be hit. */
    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.mount() != null && !fight.fighters(settings.radius).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        fight.holdTarget(true);
        Mob beast = fight.mount();
        fight.animate(beast, "bellow", Math.max(1, settings.windupTicks));
        if (beast != null) beast.getWorld().playSound(beast.getLocation(), Sound.ENTITY_RAVAGER_STUNNED, 2f, 0.7f);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob beast = fight.mount();
        if (beast == null) {
            fight.holdTarget(false);
            return true;
        }
        beast.getPathfinder().stopPathfinding();
        if (ticks < Math.max(1, settings.windupTicks)) {
            if (ticks % 4 == 1) Fx.circle(beast.getLocation(), settings.radius, Fx.BLOOD);
            return false;
        }

        Location at = beast.getLocation();
        beast.playEffect(EntityEffect.RAVAGER_ROARED);
        at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_ROAR, 2.5f, 0.8f);
        for (Player player : fight.fighters(settings.radius)) {
            fight.hurt(player, beastDamage.applyAsDouble(settings.damage));
            Vector away = BossMoves.toward(beast, player.getLocation());
            away = away.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : away.normalize();
            player.setVelocity(away.multiply(Math.max(0, settings.knockback)).setY(settings.knockup));
        }
        fight.holdTarget(false);
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.holdTarget(false);
    }
}
