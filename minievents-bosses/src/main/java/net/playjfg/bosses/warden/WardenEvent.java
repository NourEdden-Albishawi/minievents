package net.playjfg.bosses.warden;

import net.kyori.adventure.bossbar.BossBar;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossGear;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.warden.ability.AbsoluteZeroAbility;
import net.playjfg.bosses.warden.ability.FrostBreathAbility;
import net.playjfg.bosses.warden.ability.FrozenGuardAbility;
import net.playjfg.bosses.warden.ability.GlacierSpikesAbility;
import net.playjfg.bosses.warden.ability.IcePrisonAbility;
import net.playjfg.bosses.warden.ability.IceFx;
import net.playjfg.bosses.warden.ability.IceRushAbility;
import net.playjfg.bosses.warden.ability.WhiteoutAbility;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Stray;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** The Frost Warden: a slow, giant stray with an ice crown. Its hits stack {@link Frostbite}. */
public final class WardenEvent extends BossFight {

    public static final String TYPE_ID = "frost_warden";

    private final BossesConfig.FrostWarden config;
    private final Frostbite frostbite;
    private final IcePrisonAbility icePrison;
    private final AbsoluteZeroAbility absoluteZero;
    private @Nullable Orbit crown;
    private boolean vanished;
    /** When each player last got Frostbite from a normal hit. */
    private final Map<UUID, Long> lastChill = new ConcurrentHashMap<>();

    public WardenEvent(@NotNull Plugin plugin, @NotNull BossesConfig.FrostWarden config, @NotNull String spawnName,
                       @NotNull Location spawn, @NotNull BossRewardService rewards, @NotNull WardenModule module) {
        super(plugin, config, spawnName, spawn, rewards, module);
        this.config = config;
        this.frostbite = new Frostbite(this, config.frostbite, config.items.lantern.frostbitePercent);
        this.icePrison = new IcePrisonAbility(config.abilities.icePrison);
        this.absoluteZero = new AbsoluteZeroAbility(config, frostbite);
    }

    @Override protected @NotNull Class<? extends Mob> bossType() { return Stray.class; }
    @Override protected @NotNull BossAbility createUltimate() { return absoluteZero; }
    @Override protected @NotNull BossBar.Color barColor() { return BossBar.Color.BLUE; }

    @Override
    protected @NotNull List<BossAbility> createAbilities() {
        BossesConfig.WardenAbilities a = config.abilities;
        return List.of(
                new GlacierSpikesAbility(a.glacierSpikes, frostbite),
                new IceRushAbility(a.iceRush, frostbite),
                new WhiteoutAbility(a.whiteout, frostbite, this::vanish),
                new FrozenGuardAbility(a.frozenGuard, config.hud.slaveNameTag),
                icePrison,
                new FrostBreathAbility(a.frostBreath, frostbite)
        );
    }

    @Override
    protected void setUpBoss(@NotNull Mob mob) {
        setAttribute(mob, Attribute.STEP_HEIGHT, 1.1);
        if (mob instanceof Stray stray) StrayGear.setUp(stray);
    }

    @Override
    protected void onSpawned(@NotNull Mob mob) {
        if (mob instanceof Stray stray) StrayGear.arm(stray, config.body.weapon);
        putOnCrown(mob);
    }

    private void putOnCrown(@NotNull Mob mob) {
        float scale = (float) config.boss.scale;
        crown = new Orbit(fx(), mob.getLocation(), Look.named(config.body.crownBlock, Material.PACKED_ICE), Math.clamp(config.body.crownShards, 0, 24),
                0.08f * scale, 0.28f * scale, 0.08f * scale);
        crown.setUp(shards -> onlyWithoutModel(mob, shards)); // the model has its own crown
    }

    @Override
    protected @NotNull String modelOf(@NotNull Mob mob) {
        return TYPE_ID;
    }

    @Override
    protected @NotNull Color modelGlow(@NotNull Mob mob) {
        return FrozenGuardAbility.GLOW;
    }

    /** Hides or shows the boss together with its crown and weapon, which stay visible on an invisible mob. */
    private void vanish(boolean hide) {
        Mob mob = boss();
        if (mob == null || !mob.isValid() || vanished == hide) return;
        vanished = hide;
        setHidden(hide);
        mob.getEquipment().setItemInMainHand(hide ? ItemStack.empty() : BossGear.weapon(config.body.weapon));
        if (hide && crown != null) {
            crown.remove();
            crown = null;
        } else if (!hide && !isOver()) {
            putOnCrown(mob);
        }
    }

    @Override
    protected void onFightTick(@NotNull Mob mob, long ticks) {
        if (crown != null && ticks % modelTicks() == 0) {
            crown.update(mob.getLocation().add(0, mob.getHeight(), 0), ticks * 0.05, 0.36 * config.boss.scale, 0.1 * config.boss.scale, modelTicks());
        }
        if (config.body.snow && !vanished && ticks % 7 == 0) {
            // Snow falls off his shoulders.
            ThreadLocalRandom random = ThreadLocalRandom.current();
            double wide = mob.getWidth(), high = mob.getHeight();
            Location from = mob.getLocation().add(random.nextDouble(-wide, wide), high * random.nextDouble(0.5, 0.9), random.nextDouble(-wide, wide));
            fx().fly(from, from.clone().add(random.nextDouble(-0.5, 0.5), -high * 0.45, random.nextDouble(-0.5, 0.5)), 16, 0.2f, IceFx.SNOW);
        }
        if (ticks % Frostbite.INTERVAL == 0) frostbite.tick(ticks);
        timedMelee(mob, config.body.attackIntervalTicks);
    }

    @Override
    protected void onMeleeHit(@NotNull Player player) {
        long now = System.currentTimeMillis();
        Long last = lastChill.get(player.getUniqueId());
        if (last != null && now - last < config.frostbite.meleeStackSeconds * 1000) return;
        lastChill.put(player.getUniqueId(), now);
        frostbite.add(player, config.frostbite.meleeStacks);
    }

    @Override
    protected void onMinionHit(@NotNull Player player) {
        frostbite.add(player, config.abilities.frozenGuard.stacks);
    }

    @Override
    protected void onInteract(@NotNull Player player, @NotNull Entity entity) {
        absoluteZero.interact(player, entity);
    }

    @Override
    protected void onBlockedHit(@NotNull Mob mob) {
        sound("blocked", mob.getLocation());
    }

    // ---- What he looks like ----

    @Override
    protected @NotNull Arena createArena() {
        return new WardenArena(this);
    }

    /** A crystal bursts open, and he's inside. */
    @Override
    protected void showArrival(@NotNull Mob mob) {
        Location at = mob.getLocation(), middle = at.clone().add(0, mob.getHeight() / 2, 0);
        fx().beam(at, 40, 1.8f, 24, IceFx.GLASS, IceFx.WHITE);
        fx().flash(middle, (float) mob.getHeight(), IceFx.ICE, IceFx.LIGHT);
        IceFx.shatter(this, middle, 20, 4.5);
        IceFx.nova(this, at, 11);
        IceFx.gust(this, at, 14, 7);
    }

    @Override
    protected @NotNull Look @NotNull [] chips(@NotNull Mob mob) {
        return new Look[]{IceFx.PACKED, IceFx.ICE, IceFx.BLUE};
    }

    @Override
    protected @NotNull Look @NotNull [] minionChips() {
        return new Look[]{IceFx.PACKED, IceFx.SNOW, Look.of(Material.BONE_BLOCK)};
    }

    @Override
    protected void showHit(@NotNull Mob mob, @NotNull Player player) {
        Location at = player.getLocation();
        fx().sparks(at.clone().add(0, 1, 0), 8, 1.8, IceFx.PACKED, IceFx.WHITE);
        ground().cover(at, 1.2, 24, 4, IceFx.SNOW, IceFx.PACKED);
    }

    @Override
    protected void onDeathEffect(@NotNull Mob mob) {
        // The cold leaves him all at once.
        Location at = mob.getLocation(), middle = at.clone().add(0, mob.getHeight() * 0.5, 0);
        fx().flash(middle, (float) mob.getHeight() * 1.2f, IceFx.ICE, IceFx.WHITE);
        fx().beam(at, 45, 2, 28, IceFx.GLASS, IceFx.WHITE);
        IceFx.nova(this, at, 13);
        IceFx.gust(this, at, 18, 8);
        if (!config.visuals.deathShatter) return;
        IceFx.shatter(this, middle, 28, 5);
        fx().burst(middle, 10, 3, 4, IceFx.SNOW);
    }

    @Override
    protected void onFightOver() {
        frostbite.clearAll();
        icePrison.release(this);
    }
}
