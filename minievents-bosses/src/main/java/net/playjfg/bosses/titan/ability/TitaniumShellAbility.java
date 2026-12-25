package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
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
    /** Splinters of light that circle the other way. */
    private @Nullable Orbit sparks;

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
        fight.fx().ring(boss.getLocation(), settings.burstRadius, 0.8, 9, 0.3f, TitaniumFx.ENERGY);
        fight.fx().flash(boss.getLocation().add(0, boss.getHeight() / 2, 0), (float) boss.getHeight(), TitaniumFx.GLASS);
        if (settings.plates) {
            float plateSize = (float) Math.max(1.0, boss.getHeight() * 0.35);
            plates = new Orbit(fight.fx(), boss.getLocation(), TitaniumFx.IRON, 4, plateSize, plateSize * 1.3f, 0.15f);
            sparks = new Orbit(fight.fx(), boss.getLocation(), TitaniumFx.ENERGY, 6, 0.14f, plateSize * 0.7f, 0.14f);
        }
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;

        Orbit shell = plates, light = sparks;
        if (ticks % 2 == 0 && shell != null && light != null) {
            Location at = boss.getLocation();
            shell.update(at, ticks * 0.12, boss.getWidth() * 1.1, boss.getHeight() * 0.45, 2);
            light.update(at, ticks * -0.2, boss.getWidth() * 1.35, boss.getHeight() * (0.5 + 0.3 * Math.sin(ticks * 0.15)), 2);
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

        fight.sound("titanium-shell-burst", at);
        Material shard = Material.matchMaterial(settings.shardMaterial);
        if (shard == null || !shard.isItem() || shard.isAir()) shard = Material.IRON_INGOT;
        TitaniumFx.shards(fight, chest, Look.item(new ItemStack(shard)), Math.max(0, settings.shardCount), radius);
        fight.fx().ring(at, 1, radius, 6, 0.4f, TitaniumFx.ENERGY);
        fight.fx().sparks(chest, 10, radius * 0.6, TitaniumFx.IRON, TitaniumFx.ENERGY);
        fight.ground().wave(at, 1.5, radius, 0.9, 0.5, 26);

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
        Orbit shell = plates, light = sparks;
        plates = sparks = null;
        if (shell != null) shell.remove();
        if (light != null) light.remove();
        Mob boss = fight.boss();
        if (boss == null || !boss.isValid()) return;
        boss.setGlowing(false);
        fight.sound("titanium-shell-end", boss.getLocation());
        fight.fx().burst(boss.getLocation().add(0, boss.getHeight() * 0.5, 0), 10, 3, TitaniumFx.IRON, TitaniumFx.PLATE);
    }
}
