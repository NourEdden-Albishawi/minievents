package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import org.bukkit.EntityEffect;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;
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
    /** It breathes in first. The roar itself comes at the end of that. */
    @Override public @NotNull String sound() { return "roar-breath"; }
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
        int windup = Math.max(1, settings.windupTicks);
        fight.animate(beast, "bellow", windup);
        if (beast != null) fight.marks().circle(beast.getLocation(), settings.radius, windup, BeastFx.DANGER);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob beast = fight.mount();
        if (beast == null) {
            fight.holdTarget(false);
            return true;
        }
        beast.getPathfinder().stopPathfinding();
        Location at = beast.getLocation();
        if (ticks < Math.max(1, settings.windupTicks)) {
            // It breathes in so hard that dust and dirt fly into its mouth.
            if (ticks % 2 == 0) {
                Location mouth = at.clone().add(0, beast.getHeight() * 0.6, 0).add(at.getDirection().setY(0).multiply(beast.getWidth() * 0.8));
                double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                Location from = at.clone().add(Math.cos(angle) * settings.radius, 0.3, Math.sin(angle) * settings.radius);
                fight.fx().fly(from, mouth, 7, 0.4f, ticks % 4 == 0 ? BeastFx.DUST : BeastFx.DIRT);
            }
            return false;
        }
        beast.playEffect(EntityEffect.RAVAGER_ROARED);
        fight.roar();
        BeastFx.blast(fight, at, settings.radius, BeastFx.AMBER);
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
