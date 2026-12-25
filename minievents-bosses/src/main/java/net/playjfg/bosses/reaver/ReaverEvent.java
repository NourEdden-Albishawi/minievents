package net.playjfg.bosses.reaver;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossGear;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.reaver.ability.AxeThrowAbility;
import net.playjfg.bosses.reaver.ability.BloodFx;
import net.playjfg.bosses.reaver.ability.BloodMoonAbility;
import net.playjfg.bosses.reaver.ability.BloodThrallsAbility;
import net.playjfg.bosses.reaver.ability.ButchersComboAbility;
import net.playjfg.bosses.reaver.ability.LeapingSlamAbility;
import net.playjfg.bosses.reaver.ability.WhirlwindAbility;
import net.playjfg.bosses.reward.BossRewardService;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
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
import java.util.concurrent.ThreadLocalRandom;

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
            sound("frenzy-lost", mob.getLocation());
        }
        if (config.body.drippingAxes && !axesThrown && frenzy.stacks() > 0 && ticks % (9 - Math.round(6 * frenzy.level())) == 0) drip(mob);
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
        Location at = mob.getLocation();
        // The pitch climbs with the stacks, so players hear how close he is.
        sound("frenzy", at, 0.8 + 0.6 * frenzy.level());
        if (frenzy.isFull()) {
            updateAxes(mob);
            sound("frenzy-full", at);
            roar();
            fx().ring(at, 1, 7, 9, 0.5f, BloodFx.GLOW);
            fx().sparks(at.clone().add(0, mob.getHeight() / 2, 0), 14, 3.5, BloodFx.GLOW, BloodFx.THICK);
            BloodFx.veins(this, at, 7, 6, 40);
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

    /** Blood drips off his axes. More of it, and it shines, at full Frenzy. */
    private void drip(@NotNull Mob mob) {
        Location at = mob.getLocation();
        double yaw = Math.toRadians(at.getYaw());
        Vector side = new Vector(Math.cos(yaw), 0, Math.sin(yaw)).multiply(mob.getWidth() * 0.65);
        Vector front = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)).multiply(mob.getWidth() * 0.5);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location axe = at.add(front).add(side.multiply(random.nextBoolean() ? 1 : -1)).add(0, mob.getHeight() * 0.4, 0);
        Location ground = Ground.at(axe, 0, 4);
        if (ground == null) return;
        Look look = frenzy.isFull() ? BloodFx.GLOW : BloodFx.BLOOD;
        fx().fly(axe, ground, 7, (float) (0.12 + 0.1 * frenzy.level()), look);
        if (random.nextInt(3) == 0) ground().plate(ground, (float) random.nextDouble(0.2, 0.5), 30, BloodFx.BLOOD);
    }

    // ---- What he looks like ----

    @Override
    protected @NotNull Arena createArena() {
        return new ReaverArena(this, frenzy);
    }

    /** He rises out of a pool of blood. */
    @Override
    protected void showArrival(@NotNull Mob mob) {
        Location at = mob.getLocation();
        fx().beam(at, 40, 1.8f, 24, BloodFx.GLASS, BloodFx.GLOW);
        ground().cover(at, 6, 80, 60, BloodFx.BLOOD, BloodFx.BLOOD, BloodFx.DARK);
        BloodFx.veins(this, at, 8, 9, 60);
        BloodFx.spikes(this, at, 2, 6, 12, 2.4);
        BloodFx.splash(this, at.clone().add(0, 1, 0), 18, 4.5);
    }

    @Override
    protected @NotNull Look @NotNull [] chips(@NotNull Mob mob) {
        return new Look[]{BloodFx.BLOOD, BloodFx.DARK, BloodFx.THICK};
    }

    @Override
    protected @NotNull Look @NotNull [] minionChips() {
        return new Look[]{BloodFx.BLOOD, BloodFx.DARK};
    }

    /** On top of what the axe does, blood splashes where someone was hit. */
    @Override
    protected void showHit(@NotNull Mob mob, @NotNull Player player) {
        Location at = player.getLocation();
        Vector way = BossMoves.toward(mob, at);
        fx().slash(mob.getLocation().add(0, mob.getHeight() * 0.45, 0), way, Math.max(2, way.length()), ThreadLocalRandom.current().nextDouble(-0.6, 0.6),
                ThreadLocalRandom.current().nextBoolean(), BloodFx.GLASS);
        fx().burst(at.clone().add(0, 1, 0), 5, 1.6, BloodFx.BLOOD, BloodFx.DARK);
    }

    @Override
    protected void onDeathEffect(@NotNull Mob mob) {
        Location at = mob.getLocation(), middle = at.clone().add(0, mob.getHeight() * 0.5, 0);
        fx().flash(middle, (float) mob.getHeight(), BloodFx.GLASS, BloodFx.GLOW);
        fx().beam(at, 45, 2, 28, BloodFx.GLASS, BloodFx.GLOW);
        fx().ring(at, 1, 13, 12, 0.6f, BloodFx.GLOW);
        BloodFx.veins(this, at, 8, 10, 60);
        ground().cover(at, 7, 90, 60, BloodFx.BLOOD, BloodFx.BLOOD, BloodFx.DARK);
        ground().rain(at, 9, 24, 30, 0.08f, 0.8f, 8, BloodFx.BLOOD, BloodFx.THICK);
        if (config.visuals.deathShatter) fx().burst(middle, 28, 5, BloodFx.THICK, BloodFx.DARK, BloodFx.BLOOD);
    }
}
