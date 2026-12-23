package net.playjfg.bosses.beastmaster;

import com.destroystokyo.paper.entity.ai.GoalType;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.beastmaster.ability.BoltVolleyAbility;
import net.playjfg.bosses.beastmaster.ability.RampageAbility;
import net.playjfg.bosses.beastmaster.ability.RoarAbility;
import net.playjfg.bosses.beastmaster.ability.SpearRushAbility;
import net.playjfg.bosses.beastmaster.ability.StampedeAbility;
import net.playjfg.bosses.beastmaster.ability.TrampleAbility;
import net.playjfg.bosses.beastmaster.ability.WolfPackAbility;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossGear;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.reward.BossRewardService;
import org.bukkit.Color;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Raider;
import org.bukkit.entity.Ravager;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The Beastmaster fight: a pillager riding a giant ravager, each with its own health.
 * Killing one makes the other stronger: the rider fights on foot, or the beast goes Rabid.
 */
public final class BeastmasterEvent extends BossFight {

    public static final String TYPE_ID = "beastmaster";

    private static final NamespacedKey FIRST_KILL = new NamespacedKey("bosses", "first_kill");
    /** How often the rider on foot plans his path again. */
    private static final int REPATH_TICKS = 5;

    private final BossesConfig.Beastmaster config;
    private boolean rabid;
    private volatile @Nullable StampedeAbility stampede;

    public BeastmasterEvent(@NotNull Plugin plugin, @NotNull BossesConfig.Beastmaster config, @NotNull String spawnName,
                            @NotNull Location spawn, @NotNull BossRewardService rewards, @NotNull BeastmasterModule module) {
        super(plugin, config, spawnName, spawn, rewards, module);
        this.config = config;
    }

    @Override protected @NotNull Class<? extends Mob> bossType() { return Pillager.class; }
    @Override protected @NotNull Class<? extends Mob> mountType() { return Ravager.class; }
    @Override protected @NotNull BossBar.Color barColor() { return BossBar.Color.GREEN; }
    @Override protected @NotNull BossBar.Color mountBarColor() { return BossBar.Color.YELLOW; }
    /** Made in createAbilities, because it uses some of the same attacks. */
    @Override protected @Nullable BossAbility createUltimate() { return stampede; }

    /** The bar isn't an entity, so it has to go even if the boss itself is already gone. */
    @Override
    protected void onFightOver() {
        StampedeAbility running = stampede;
        if (running != null) running.hideBar();
    }

    /** Each one checks for itself whether the rider and the beast it needs are still alive. */
    @Override
    protected @NotNull List<BossAbility> createAbilities() {
        BossesConfig.BeastmasterAbilities a = config.abilities;
        BossAbility volley = new BoltVolleyAbility(a.boltVolley), rush = new SpearRushAbility(a.spearRush);
        stampede = new StampedeAbility(config.stampede, List.of(volley, rush));
        return List.of(
                new TrampleAbility(a.trample),
                new RoarAbility(a.roar, this::beastDamage),
                volley,
                new WolfPackAbility(a.wolfPack, config.hud.slaveNameTag),
                rush,
                new RampageAbility(a.rampage));
    }

    private double beastDamage(double damage) {
        return rabid ? damage * (1 + Math.max(-100, config.firstKill.beastDamagePercent) / 100) : damage;
    }

    @Override
    protected @NotNull List<String> extraTags() {
        return List.of("rider_health", "rider_max", "beast_health", "beast_max");
    }

    @Override
    public @Nullable String placeholder(@NotNull String key, @Nullable UUID player) {
        return switch (key) {
            case "rider_health" -> format(riderHealth());
            case "rider_max" -> format(riderMaxHealth());
            case "beast_health" -> format(mountHealth());
            case "beast_max" -> format(mountMaxHealth());
            default -> super.placeholder(key, player);
        };
    }

    // ---- Bodies ----

    @Override
    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists on 26.3+ servers
    protected void setUpBoss(@NotNull Mob mob) {
        mob.setRemoveWhenFarAway(false);
        mob.setCanPickupItems(false);
        setAttribute(mob, Attribute.STEP_HEIGHT, 1.1);
        if (mob instanceof Ravager) setAttribute(mob, Attribute.ATTACK_KNOCKBACK, Math.max(0, config.beast.attackKnockback));
    }

    @Override
    protected void onSpawned(@NotNull Mob mob) {
        if (mob instanceof Raider raider) { // no joining a village raid, no banner on his head
            raider.setCanJoinRaid(false);
            raider.setPatrolLeader(false);
        }
        if (mob instanceof Pillager) {
            // A rider with goals of its own would steer the beast. On foot, the fight moves him instead.
            // Only swimming stays, so he doesn't sink.
            for (GoalType type : List.of(GoalType.MOVE, GoalType.LOOK, GoalType.TARGET)) {
                Bukkit.getMobGoals().removeAllGoals(mob, type);
            }
            hold(mob, config.body.mountedWeapon);
        } else {
            Bukkit.getMobGoals().removeAllGoals(mob, GoalType.TARGET); // the fight picks targets instead
        }
    }

    private static void hold(@NotNull Mob mob, @NotNull String weapon) {
        EntityEquipment equipment = mob.getEquipment();
        equipment.clear();
        equipment.setItemInMainHand(BossGear.weapon(weapon));
    }

    @Override
    protected @NotNull String modelOf(@NotNull Mob mob) {
        return mob instanceof Ravager ? "war_beast" : TYPE_ID;
    }

    @Override
    protected @NotNull Color modelGlow(@NotNull Mob mob) {
        return mob instanceof Ravager ? WolfPackAbility.BEAST_GLOW : Color.fromRGB(0x8CFF5A);
    }

    // ---- Every tick ----

    @Override
    protected void onFightTick(@NotNull Mob mob, long ticks) {
        if (mob instanceof Ravager beast) tickBeast(beast, ticks);
        else tickOnFoot(mob, ticks);
    }

    private void tickBeast(@NotNull Ravager beast, long ticks) {
        // A ravager stops after each hit, gets stunned by shields, and sets its own speed every tick. Undo all three.
        beast.setAttackTicks(0);
        beast.setStunnedTicks(0);
        beast.setRoarTicks(0);
        setAttribute(beast, Attribute.MOVEMENT_SPEED, speedOf(beast));

        Mob rider = rider();
        if (rider != null && ticks % 5 == 0 && beast.equals(rider.getVehicle()) && beast.getTarget() instanceof Player target
                && Bukkit.isOwnedByCurrentRegion(target)) {
            rider.lookAt(target);
        }
        if (rabid && ticks % 4 == 0) {
            Location head = beast.getLocation().add(0, beast.getHeight() * 0.8, 0);
            beast.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, head, 1, beast.getWidth() * 0.4, 0.3, beast.getWidth() * 0.4, 0);
        }
        timedMelee(beast, Math.max(1, config.beast.attackIntervalTicks));
    }

    private void tickOnFoot(@NotNull Mob rider, long ticks) {
        if (ticks % REPATH_TICKS == 0 && rider.hasAI()) {
            if (rider.getTarget() instanceof Player target && Bukkit.isOwnedByCurrentRegion(target)) {
                rider.lookAt(target);
                rider.getPathfinder().moveTo(target);
            } else {
                rider.getPathfinder().stopPathfinding();
            }
        }
        timedMelee(rider, Math.max(1, config.body.attackIntervalTicks));
    }

    @Override
    protected void strike(@NotNull Mob mob, @NotNull Player target) {
        unstunnable(mob, () -> super.strike(mob, target));
    }

    @Override
    public void hurt(@NotNull Player player, double amount) {
        unstunnable(boss(), () -> super.hurt(player, amount));
    }

    /** While it counts as roaring, a hit on a shield can't stun the beast or play the stunned animation. */
    private static void unstunnable(@Nullable Mob mob, @NotNull Runnable hit) {
        if (!(mob instanceof Ravager beast)) {
            hit.run();
            return;
        }
        beast.setRoarTicks(1);
        try {
            hit.run();
        } finally {
            beast.setRoarTicks(0);
        }
    }

    // ---- First kill ----

    @Override
    protected void onLeftAlone(@NotNull Mob survivor) {
        BossesConfig.FirstKill bonus = config.firstKill;
        rabid = survivor instanceof Ravager;
        animate(survivor, "roar", 0);
        if (rabid) setModelGlow(Color.fromRGB(0xFF5A1E));
        if (rabid) {
            boost(survivor, Attribute.ATTACK_DAMAGE, bonus.beastDamagePercent);
            survivor.getWorld().playSound(survivor.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 2f, 0.6f);
        } else {
            hold(survivor, config.body.footWeapon);
            survivor.setAggressive(true); // raises the spear
            setAttribute(survivor, Attribute.MOVEMENT_SPEED, speedOf(survivor));
            boost(survivor, Attribute.MOVEMENT_SPEED, bonus.riderSpeedPercent);
            survivor.getWorld().playSound(survivor.getLocation(), Sound.ENTITY_PILLAGER_CELEBRATE, 2f, 0.7f);
        }
        announce(rabid ? bonus.riderDiedMessage : bonus.beastDiedMessage, Placeholder.parsed("beast", config.beast.name));
    }

    private static void boost(@NotNull Mob mob, @NotNull Attribute attribute, double percent) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(FIRST_KILL);
        if (percent != 0) {
            instance.addTransientModifier(new AttributeModifier(FIRST_KILL, Math.max(-100, percent) / 100,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    // ---- Effects ----

    @Override
    protected void onDeathEffect(@NotNull Mob mob) {
        boolean beast = mob instanceof Ravager;
        mob.getWorld().playSound(mob.getLocation(), beast ? Sound.ENTITY_RAVAGER_DEATH : Sound.ENTITY_PILLAGER_DEATH, 2f, 0.6f);
        if (!config.visuals.deathShatter) return;
        Location middle = mob.getLocation().add(0, mob.getHeight() * 0.5, 0);
        Material first = beast ? Material.COARSE_DIRT : Material.DARK_OAK_PLANKS;
        Material second = beast ? Material.BONE_BLOCK : Material.EMERALD_BLOCK;
        DisplayFx.debris(this, middle, first.createBlockData(), 14, 3.5);
        DisplayFx.debris(this, middle, second.createBlockData(), 10, 4.5);
    }
}
