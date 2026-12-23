package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The Rabid beast charges several times in a row, each time at a player it hasn't gone for yet. */
public final class RampageAbility implements BossAbility {

    private final BossesConfig.Rampage settings;
    private final Set<UUID> chased = new HashSet<>();
    private @Nullable Charge charge;
    private int chargesDone;

    public RampageAbility(@NotNull BossesConfig.Rampage settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "rampage"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.mount() != null && fight.rider() == null && !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        chased.clear();
        chargesDone = 0;
        charge = null;
        fight.holdTarget(true);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob beast = fight.mount();
        if (beast != null) {
            if (charge == null) charge = next(fight, beast);
            if (charge != null) {
                if (charge.tick(fight, beast)) charge = null;
                return false;
            }
        }
        cancel(fight);
        return true;
    }

    /** The next charge, or null when there are none left. */
    private @Nullable Charge next(@NotNull BossFight fight, @NotNull Mob beast) {
        if (chargesDone >= Math.max(1, settings.charges)) return null;
        List<Player> players = fight.fighters(settings.range);
        List<Player> fresh = players.stream().filter(player -> !chased.contains(player.getUniqueId())).toList();
        Player target = BossMoves.random(fresh.isEmpty() ? players : fresh);
        if (target == null) return null;
        chased.add(target.getUniqueId());
        chargesDone++;
        return new Charge(fight, beast, target, settings.length, settings.width, settings.windupTicks,
                settings.speed, settings.damage, settings.knockback);
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        charge = null;
        Charge.rest(fight, fight.mount());
        fight.holdTarget(false);
    }
}
