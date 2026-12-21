package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.titan.TitanEvent;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.IronGolem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The boss hardens: melee damage is partly reflected to the attacker and arrows bounce off.
 * The reflecting itself happens in TitanEvent.handleDamage while the shell is on.
 */
public final class TitaniumShellAbility implements TitanAbility {

    private final BossesConfig.TitaniumShell settings;

    public TitaniumShellAbility(@NotNull BossesConfig.TitaniumShell settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "titanium-shell"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public void start(@NotNull TitanEvent fight) {
        IronGolem boss = fight.boss();
        if (boss == null) return;
        boss.setGlowing(true);
        fight.setShell(true, settings.reflectPercent, settings.damageTakenPercent);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 2f, 1.4f);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_ANVIL_USE, 1.5f, 0.6f);
    }

    @Override
    public boolean tick(@NotNull TitanEvent fight, int ticks) {
        IronGolem boss = fight.boss();
        if (boss == null) return true;

        if (ticks % 2 == 0) {
            Location center = boss.getLocation().add(0, boss.getHeight() / 2, 0);
            double radius = boss.getWidth() * 0.8;
            for (int i = 0; i < 6; i++) {
                double angle = ticks * 0.3 + (Math.PI * 2 / 6) * i;
                double y = Math.sin(ticks * 0.2 + i) * boss.getHeight() / 2;
                center.getWorld().spawnParticle(Particle.END_ROD,
                        center.clone().add(Math.cos(angle) * radius, y, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
            }
        }

        if (ticks >= Math.max(1, settings.durationSeconds) * 20) {
            end(fight);
            return true;
        }
        return false;
    }

    @Override
    public void cancel(@NotNull TitanEvent fight) {
        end(fight);
    }

    private void end(@NotNull TitanEvent fight) {
        fight.setShell(false, 0, 100);
        IronGolem boss = fight.boss();
        if (boss == null || !boss.isValid()) return;
        boss.setGlowing(false);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.5f, 1.2f);
    }
}
