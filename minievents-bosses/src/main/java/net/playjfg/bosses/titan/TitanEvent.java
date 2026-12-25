package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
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
        if (golem != null && isNews("shell")) {
            sound("titanium-shell-hit", golem.getLocation());
            fx().sparks(golem.getLocation().add(0, golem.getHeight() / 2, 0), 7, 2.4, TitaniumFx.IRON, TitaniumFx.ENERGY);
        }
        if (damager instanceof Projectile) return -1; // arrows bounce off the shell

        double reflected = damage * shellReflect;
        if (reflected > 0 && golem != null) {
            // As a hit of the shell. A plain one would count as his punch, with the swing, the sound and everything.
            attacker.getScheduler().run(plugin(), t -> hurt(attacker, reflected), null);
        }
        return damage * shellTaken;
    }

    @Override
    protected void onBlockedHit(@NotNull Mob mob) {
        sound("blocked", mob.getLocation());
    }

    // ---- What he looks like ----

    @Override
    protected @NotNull Arena createArena() {
        return new TitanArena(this);
    }

    /** He lands like a meteor. */
    @Override
    protected void showArrival(@NotNull Mob mob) {
        Location at = mob.getLocation();
        fx().beam(at, 45, 1.8f, 24, TitaniumFx.GLASS, TitaniumFx.LIGHT);
        fx().burst(at.clone().add(0, 0.5, 0), 16, 4.5, 3, Look.ground(at), TitaniumFx.IRON);
        ground().cracks(at, 8, 7, 60, TitaniumFx.CRACK, TitaniumFx.ENERGY);
        ground().wave(at, 1.5, 9, 0.8, 1, 70);
    }

    @Override
    protected @NotNull Look @NotNull [] chips(@NotNull Mob mob) {
        return new Look[]{TitaniumFx.IRON, TitaniumFx.PLATE, TitaniumFx.BARS};
    }

    @Override
    protected @NotNull Look @NotNull [] minionChips() {
        return new Look[]{TitaniumFx.IRON, TitaniumFx.PLATE};
    }

    @Override
    protected void showHit(@NotNull Mob mob, @NotNull Player player) {
        Location at = player.getLocation();
        fx().sparks(at.clone().add(0, 1, 0), 8, 1.9, TitaniumFx.IRON, TitaniumFx.ENERGY);
        ground().shake(at, 2, 0.4, 9);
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
