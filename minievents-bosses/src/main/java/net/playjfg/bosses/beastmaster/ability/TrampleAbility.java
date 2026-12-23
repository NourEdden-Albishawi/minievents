package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** While ridden: the beast charges down a marked lane, rider and all. */
public final class TrampleAbility implements BossAbility {

    private final BossesConfig.Trample settings;
    private @Nullable Charge charge;

    public TrampleAbility(@NotNull BossesConfig.Trample settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "trample"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.mount() != null && fight.rider() != null && !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        charge = null;
        Mob beast = fight.mount();
        Player target = BossMoves.random(fight.fighters(settings.range));
        if (beast == null || target == null) return;
        fight.holdTarget(true);
        charge = new Charge(fight, beast, target, settings.length, settings.width, settings.windupTicks,
                settings.speed, settings.damage, settings.knockback);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob beast = fight.mount();
        if (beast != null && charge != null && !charge.tick(fight, beast)) return false;
        cancel(fight);
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        charge = null;
        Charge.rest(fight, fight.mount());
        fight.holdTarget(false);
    }
}
