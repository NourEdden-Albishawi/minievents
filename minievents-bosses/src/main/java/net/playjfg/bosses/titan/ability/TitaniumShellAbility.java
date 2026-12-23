package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The boss hardens: melee damage is partly reflected to the attacker and arrows bounce off
 * (that part happens in TitanEvent.modifyDamage while the shell is on). While hardened, titanium
 * plates circle it and it fires a ring of shards every few seconds that hurts and pushes back
 * anyone standing close.
 */
public final class TitaniumShellAbility implements BossAbility {

    /** Turns the damage reflection on or off. */
    @FunctionalInterface
    public interface ShellSwitch {
        void set(boolean active, double reflectPercent, double damageTakenPercent);
    }

    private final BossesConfig.TitaniumShell settings;
    private final ShellSwitch shell;
    private @Nullable Orbit plates;

    public TitaniumShellAbility(@NotNull BossesConfig.TitaniumShell settings, @NotNull ShellSwitch shell) {
        this.settings = settings;
        this.shell = shell;
    }

    @Override public @NotNull String id() { return "titanium-shell"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        boss.setGlowing(true);
        fight.animate("shell", 0);
        shell.set(true, settings.reflectPercent, settings.damageTakenPercent);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 2f, 1.4f);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_ANVIL_USE, 1.5f, 0.6f);

        if (settings.plates) {
            float plateSize = (float) Math.max(1.0, boss.getHeight() * 0.35);
            plates = new Orbit(fight, boss.getLocation(), Material.IRON_BLOCK.createBlockData(), 4,
                    plateSize, plateSize * 1.3f, 0.15f);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;

        Orbit orbit = plates;
        if (orbit != null && ticks % 2 == 0) {
            orbit.update(boss.getLocation(), ticks * 0.12, boss.getWidth() * 1.1, boss.getHeight() * 0.45, 2);
        }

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

        int interval = settings.burstIntervalTicks;
        if (interval > 0 && ticks % interval == 0) burst(fight, boss);

        if (ticks >= Math.max(1, settings.durationSeconds) * 20) {
            end(fight);
            return true;
        }
        return false;
    }

    /** Titanium Shards: a ring of shards flies out, hurting and pushing back everyone close by. */
    private void burst(@NotNull BossFight fight, @NotNull Mob boss) {
        Location at = boss.getLocation();
        Location chest = at.clone().add(0, boss.getHeight() * 0.45, 0);
        double radius = Math.max(1, settings.burstRadius);

        at.getWorld().playSound(at, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.8f);
        at.getWorld().playSound(at, Sound.ITEM_TRIDENT_RIPTIDE_1, 1.5f, 1.4f);
        at.getWorld().spawnParticle(Particle.CRIT, chest, 30, 0.6, 0.6, 0.6, 0.6);
        DisplayFx.shardRing(fight, chest, DisplayFx.material(settings.shardMaterial, Material.IRON_INGOT),
                Math.max(0, settings.shardCount), radius);

        for (Player player : fight.fighters(radius)) {
            fight.hurt(player, settings.burstDamage);
            Vector away = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) away.normalize().multiply(settings.burstKnockback);
            player.setVelocity(away.setY(0.35));
        }
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        end(fight);
    }

    private void end(@NotNull BossFight fight) {
        shell.set(false, 0, 100);
        fight.stopAnimation("shell");
        Orbit orbit = plates;
        plates = null;
        if (orbit != null) orbit.remove();
        Mob boss = fight.boss();
        if (boss == null || !boss.isValid()) return;
        boss.setGlowing(false);
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.5f, 1.2f);
        DisplayFx.debris(fight, boss.getLocation().add(0, boss.getHeight() * 0.5, 0), Material.IRON_BLOCK.createBlockData(), 8, 2.5);
    }
}
