package net.playjfg.bosses.reaver;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossGear;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.reaver.ability.AxeThrowAbility;
import net.playjfg.bosses.reaver.ability.BloodMoonAbility;
import net.playjfg.bosses.reaver.ability.BloodThrallsAbility;
import net.playjfg.bosses.reaver.ability.ButchersComboAbility;
import net.playjfg.bosses.reaver.ability.LeapingSlamAbility;
import net.playjfg.bosses.reaver.ability.WhirlwindAbility;
import net.playjfg.bosses.reward.BossRewardService;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The Blood Reaver fight. Each hit he lands makes him faster and stronger, until he misses for a while. */
public final class ReaverEvent extends BossFight {

    public static final String TYPE_ID = "blood_reaver";

    private static final NamespacedKey FRENZY = new NamespacedKey("bosses", "frenzy");
    private static final NamespacedKey CALM = new NamespacedKey("bosses", "no_anger_boost");
    /** The speed boost the game gives an angry zombified piglin. */
    private static final NamespacedKey ANGER_BOOST = NamespacedKey.minecraft("attacking");

    private static final Color FULL_FRENZY_GLOW = Color.fromRGB(0xFFB03A);

    private final BossesConfig.BloodReaver config;
    private final Frenzy frenzy;
    private long now;
    private boolean axesThrown;
    private volatile @Nullable BloodMoonAbility bloodMoon;

    public ReaverEvent(@NotNull Plugin plugin, @NotNull BossesConfig.BloodReaver config, @NotNull String spawnName,
                       @NotNull Location spawn, @NotNull BossRewardService rewards, @NotNull ReaverModule module) {
        super(plugin, config, spawnName, spawn, rewards, module);
        this.config = config;
        this.frenzy = new Frenzy(config.frenzy);
    }

    @Override protected @NotNull Class<? extends Mob> bossType() { return PigZombie.class; }

    @Override protected @NotNull BossBar.Color barColor() { return BossBar.Color.RED; }
    @Override protected @NotNull List<String> extraTags() { return List.of("frenzy"); }

    @Override
    public @Nullable String placeholder(@NotNull String key, @Nullable UUID player) {
        return key.equals("frenzy") ? frenzy.stacks() + "/" + frenzy.max() : super.placeholder(key, player);
    }

    @Override
    protected @NotNull List<BossAbility> createAbilities() {
        BossesConfig.ReaverAbilities a = config.abilities;
        List<BossAbility> attacks = List.of(
                new LeapingSlamAbility(a.leapingSlam, frenzy),
                new WhirlwindAbility(a.whirlwind, frenzy),
                new AxeThrowAbility(a.axeThrow, frenzy, config.body.weapon, this::setAxesThrown),
                new ButchersComboAbility(a.butchersCombo, frenzy));
        bloodMoon = new BloodMoonAbility(config.bloodMoon, frenzy, attacks, () -> now, this::frenzyChanged);
        List<BossAbility> all = new ArrayList<>(attacks);
        all.add(new BloodThrallsAbility(a.bloodThralls, config.hud.slaveNameTag));
        return all;
    }

    /** Made in createAbilities, because it uses the same attacks. */
    @Override
    protected @Nullable BossAbility createUltimate() {
        return bloodMoon;
    }

    @Override
    protected void onDamaged(double dealt) {
        BloodMoonAbility moon = bloodMoon;
        if (moon != null) moon.damaged(dealt);
    }

    /** The bar isn't an entity, so it has to go even if the boss itself is already gone. */
    @Override
    protected void onFightOver() {
        BloodMoonAbility moon = bloodMoon;
        if (moon != null) moon.hideBar();
    }

    // ---- Body ----

    @Override
    protected void setUpBoss(@NotNull Mob mob) {
        setAttribute(mob, Attribute.STEP_HEIGHT, 1.1);
        if (mob instanceof PigZombie piglin) PiglinGear.setUp(piglin);
    }

    @Override
    protected void onSpawned(@NotNull Mob mob) {
        if (mob instanceof PigZombie piglin) PiglinGear.arm(piglin, config.body.weapon);
    }

    @Override
    protected @NotNull String modelOf(@NotNull Mob mob) {
        return TYPE_ID;
    }

    @Override
    protected @NotNull Color modelGlow(@NotNull Mob mob) {
        return BloodThrallsAbility.GLOW;
    }

    /** Puts the axes in his hands, or takes them out while they fly. They shine at full Frenzy. */
    private void updateAxes(@NotNull Mob mob) {
        ItemStack axe = axesThrown ? ItemStack.empty() : BossGear.weapon(config.body.weapon);
        if (frenzy.isFull() && !axe.isEmpty()) axe.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
        EntityEquipment equipment = mob.getEquipment();
        equipment.setItemInMainHand(axe);
        equipment.setItemInOffHand(axe);
        setModelGlow(frenzy.isFull() ? FULL_FRENZY_GLOW : null);
    }

    private void setAxesThrown(boolean thrown) {
        if (thrown) animate("throw", 0);
        else stopAnimation("throw");
        axesThrown = thrown;
        Mob mob = boss();
        if (mob != null && mob.isValid()) updateAxes(mob);
    }

    // ---- Frenzy ----

    @Override
    protected void onFightTick(@NotNull Mob mob, long ticks) {
        now = ticks;
        if (ticks % 10 == 0) cancelAngerBoost(mob);
        if (frenzy.expire(ticks)) {
            applyFrenzy(mob);
            updateAxes(mob);
            mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_ZOMBIFIED_PIGLIN_DEATH, 1.5f, 0.6f);
        }
        if (config.body.axeParticles && !axesThrown && ticks % 3 == 0 && frenzy.stacks() > 0) axeParticles(mob);
        timedMelee(mob, frenzy.attackInterval());
    }

    @Override
    protected void onMeleeHit(@NotNull Player player) {
        landed();
    }

    @Override
    protected void onAbilityHit(@NotNull Player player) {
        landed();
    }

    /** One of his attacks hurt a player. */
    private void landed() {
        Mob mob = boss();
        if (mob == null || !frenzy.landed(now)) return;
        applyFrenzy(mob);
        // The pitch climbs with the stacks, so players hear how close he is.
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_ZOMBIFIED_PIGLIN_ANGRY, 1f, (float) (0.6 + 0.8 * frenzy.level()));
        if (frenzy.isFull()) {
            updateAxes(mob);
            mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.5f, 1.3f);
            announce(config.frenzy.fullMessage, TagResolver.empty());
        }
    }

    /** The stacks changed some other way than by a hit. */
    private void frenzyChanged() {
        Mob mob = boss();
        if (mob == null || !mob.isValid()) return;
        applyFrenzy(mob);
        updateAxes(mob);
    }

    /** Uses modifiers on top of the normal values, so it works together with the enrage speed. */
    private void applyFrenzy(@NotNull Mob mob) {
        modify(mob, Attribute.ATTACK_DAMAGE, FRENZY, frenzy.damageBonus(), AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modify(mob, Attribute.MOVEMENT_SPEED, FRENZY, frenzy.speedBonus(), AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        refreshHud();
    }

    /** Takes the game's own anger speed off again, so the configured speed is the real one. */
    private static void cancelAngerBoost(@NotNull Mob mob) {
        AttributeInstance speed = mob.getAttribute(Attribute.MOVEMENT_SPEED);
        AttributeModifier boost = speed == null ? null : speed.getModifier(ANGER_BOOST);
        AttributeModifier ours = speed == null ? null : speed.getModifier(CALM);
        double wanted = boost == null ? 0 : -boost.getAmount();
        if (wanted == (ours == null ? 0 : ours.getAmount())) return;
        modify(mob, Attribute.MOVEMENT_SPEED, CALM, wanted,
                boost == null ? AttributeModifier.Operation.ADD_NUMBER : boost.getOperation());
    }

    private static void modify(@NotNull Mob mob, @NotNull Attribute attribute, @NotNull NamespacedKey key, double amount,
                               @NotNull AttributeModifier.Operation operation) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(key);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(key, amount, operation));
    }

    /** Dark and thin at first, bright and thick at full Frenzy. */
    private void axeParticles(@NotNull Mob mob) {
        double level = frenzy.level();
        Particle.DustOptions dust = new Particle.DustOptions(
                Color.fromRGB((int) (110 + 145 * level), (int) (20 * level), (int) (20 * level)), (float) (0.8 + 0.8 * level));
        Location at = mob.getLocation();
        double yaw = Math.toRadians(at.getYaw());
        Vector side = new Vector(Math.cos(yaw), 0, Math.sin(yaw)).multiply(mob.getWidth() * 0.65);
        Vector front = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)).multiply(mob.getWidth() * 0.5);
        Location middle = at.add(front).add(0, mob.getHeight() * 0.45, 0);
        int count = 1 + (int) Math.round(4 * level);
        for (int hand = -1; hand <= 1; hand += 2) {
            mob.getWorld().spawnParticle(Particle.DUST, middle.clone().add(side.clone().multiply(hand)), count, 0.2, 0.35, 0.2, 0, dust);
        }
    }

    // ---- Effects ----

    @Override
    protected void onDeathEffect(@NotNull Mob mob) {
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_ZOMBIFIED_PIGLIN_DEATH, 2f, 0.5f);
        if (!config.visuals.deathShatter) return;
        Location middle = mob.getLocation().add(0, mob.getHeight() * 0.5, 0);
        DisplayFx.debris(this, middle, Material.REDSTONE_BLOCK.createBlockData(), 16, 3.5);
        DisplayFx.debris(this, middle, Material.NETHER_WART_BLOCK.createBlockData(), 12, 4.5);
    }
}
