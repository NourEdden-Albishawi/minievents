package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.titan.ability.AnchorThrowAbility;
import net.playjfg.bosses.titan.ability.EarthquakeAbility;
import net.playjfg.bosses.titan.ability.FighterSlavesAbility;
import net.playjfg.bosses.titan.ability.MagneticPullAbility;
import net.playjfg.bosses.titan.ability.ShatteredCoreAbility;
import net.playjfg.bosses.titan.ability.TitaniumFx;
import net.playjfg.bosses.titan.ability.TitaniumShellAbility;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** The Titan: an iron golem whose Titanium Shell reflects damage while it's up. */
public final class TitanEvent extends BossFight {

    public static final String TYPE_ID = "titan";

    private final BossesConfig.Titan config;

    // Titanium Shell
    private volatile boolean shellActive;
    private volatile double shellReflect;
    private volatile double shellTaken;

    public TitanEvent(@NotNull Plugin plugin, @NotNull BossesConfig.Titan config, @NotNull String spawnName,
                      @NotNull Location spawn, @NotNull BossRewardService rewards, @NotNull TitanModule module) {
        super(plugin, config, spawnName, spawn, rewards, module);
        this.config = config;
    }

    @Override
    protected @NotNull Class<? extends Mob> bossType() {
        return IronGolem.class;
    }

    @Override
    protected void setUpBoss(@NotNull Mob mob) {
        if (mob instanceof IronGolem golem) golem.setPlayerCreated(false);
    }

    @Override
    protected @NotNull String modelOf(@NotNull Mob mob) {
        return "titan";
    }

    @Override
    protected @NotNull Color modelGlow(@NotNull Mob mob) {
        return Color.fromRGB(0x4FE3FF);
    }

    @Override
    protected @NotNull List<BossAbility> createAbilities() {
        BossesConfig.Abilities a = config.abilities;
        return List.of(
                new FighterSlavesAbility(a.fighterSlaves, config.hud.slaveNameTag),
                new EarthquakeAbility(a.earthquake),
                new TitaniumShellAbility(a.titaniumShell, this::setShell),
                new MagneticPullAbility(a.magneticPull),
                new AnchorThrowAbility(a.anchorThrow)
        );
    }

    @Override
    protected @NotNull BossAbility createUltimate() {
        return new ShatteredCoreAbility(config);
    }

    private void setShell(boolean active, double reflectPercent, double damageTakenPercent) {
        this.shellReflect = Math.max(0, reflectPercent) / 100.0;
        this.shellTaken = Math.max(0, damageTakenPercent) / 100.0;
        this.shellActive = active;
    }

    @Override
    protected double modifyDamage(@NotNull Entity damager, @NotNull Player attacker, double damage) {
        if (!shellActive) return damage;
        Mob golem = boss();
        if (golem != null) {
            golem.getWorld().playSound(golem.getLocation(), Sound.BLOCK_ANVIL_LAND, 1f, 1.6f);
            golem.getWorld().spawnParticle(Particle.BLOCK, golem.getLocation().add(0, golem.getHeight() / 2, 0),
                    20, 0.6, 0.8, 0.6, Material.IRON_BLOCK.createBlockData());
        }
        if (damager instanceof Projectile) return -1; // arrows bounce off the shell

        double reflected = damage * shellReflect;
        if (reflected > 0 && golem != null) {
            attacker.getScheduler().run(plugin(), t -> attacker.damage(reflected, golem), null);
        }
        return damage * shellTaken;
    }

    @Override
    protected void onBlockedHit(@NotNull Mob mob) {
        mob.getWorld().playSound(mob.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 2f);
    }

    @Override
    protected void onDeathEffect(@NotNull Mob mob) {
        TitaniumFx.shatter(this, mob.getLocation(), mob.getHeight());
    }

    @Override
    protected void onFightOver() {
        shellActive = false;
    }
}
