package net.playjfg.bosses.reaver.ability;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.reaver.Frenzy;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

/**
 * The Reaver's ultimate. He is locked at full Frenzy and uses his attacks back to back while players race to deal
 * enough damage. If they make it he collapses, otherwise he heals. He can be hurt the whole time.
 */
public final class BloodMoonAbility implements BossAbility {

    /** The moon turns a bit further this often. */
    private static final int MOON_TICKS = 20;
    /** He is only pinned in place once he stands on the ground, but not later than this. */
    private static final int MAX_FALL_TICKS = 40;

    private final BossesConfig.BloodMoon settings;
    private final Frenzy frenzy;
    private final List<BossAbility> attacks;
    private final LongSupplier fightTicks;
    private final Runnable frenzyChanged;

    private final BossBar bar = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();

    private @Nullable Piece moon;
    /** Splinters that circle the moon. */
    private @Nullable Orbit halo;
    private @Nullable Orbit stars;
    private @Nullable Location sky;
    private @Nullable BossAbility attack;
    private @Nullable BossAbility lastAttack;
    private int attackTicks;
    private int nextAttackAt;
    private double goal;
    private double dealt;
    private boolean counting;
    /** Ticks since he collapsed, or -1 before that. */
    private int downTicks = -1;
    private boolean pinned;

    /**
     * @param attacks       his normal attacks, used here without their cooldowns
     * @param fightTicks    the fight's clock
     * @param frenzyChanged run after the stacks were changed from here
     */
    public BloodMoonAbility(@NotNull BossesConfig.BloodMoon settings, @NotNull Frenzy frenzy, @NotNull List<BossAbility> attacks,
                            @NotNull LongSupplier fightTicks, @NotNull Runnable frenzyChanged) {
        this.settings = settings;
        this.frenzy = frenzy;
        this.attacks = attacks;
        this.fightTicks = fightTicks;
        this.frenzyChanged = frenzyChanged;
    }

    @Override public @NotNull String id() { return "blood-moon"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return 0; }
    @Override public @Nullable String message() { return settings.message; }

    /** So a death still names the attack that did it. */
    @Override
    public @NotNull String hitCause() {
        BossAbility current = attack;
        return current == null ? id() : current.hitCause();
    }

    /** What players have to deal, given how many are there. */
    public static double goal(@NotNull BossesConfig.BloodMoon settings, int players) {
        double perPlayer = Math.max(1, settings.damagePerPlayer);
        return Math.min(perPlayer * Math.max(1, players), Math.max(1, settings.maxDamage));
    }

    /** Players took this much off his health. */
    public void damaged(double amount) {
        if (counting) dealt += amount;
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        goal = goal(settings, fight.fighters(settings.range).size());
        dealt = 0;
        counting = true;
        nextAttackAt = 10;
        frenzy.lock();
        frenzyChanged.run();
        fight.animate("roar", 0);
        raiseMoon(fight, boss);
        fight.roar();
        Location at = boss.getLocation();
        fight.fx().beam(at, (float) Math.max(1, settings.moonHeight), 1.4f, 40, BloodFx.GLASS, BloodFx.GLOW);
        fight.fx().ring(at, 1, 15, 16, 0.7f, BloodFx.GLOW);
        fight.ground().cover(at, 9, 150, 70, BloodFx.BLOOD, BloodFx.DARK, BloodFx.BLOOD);
        BloodFx.spikes(fight, at, 3, 9, 14, 2.6);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) {
            cancel(fight);
            return true;
        }
        if (downTicks >= 0) return tickDown(fight, boss);

        if (dealt >= goal) {
            collapse(fight, boss);
            return false;
        }
        int left = Math.max(1, settings.durationSeconds) * 20 - ticks;
        if (left <= 0) {
            fail(fight, boss);
            return true;
        }
        if (ticks % 5 == 1) updateBar(fight, (left + 19) / 20);
        if (ticks % 5 == 0) turnMoon(ticks);
        if (ticks % 16 == 0) fight.ground().rain(boss.getLocation(), 13, 12, 16, 0.07f, 0.9f, 8, BloodFx.BLOOD, BloodFx.THICK);
        if (ticks % 40 == 0) heartbeat(fight, boss.getLocation());
        tickAttack(fight, ticks);
        return false;
    }

    // ---- Attacks ----

    private void tickAttack(@NotNull BossFight fight, int ticks) {
        BossAbility current = attack;
        if (current != null) {
            if (!current.tick(fight, ++attackTicks)) return;
            attack = null;
            nextAttackAt = ticks + (int) Math.round(Math.max(0, settings.attackGapSeconds) * 20);
            return;
        }
        if (ticks < nextAttackAt) return; // chases and hits normally in between

        List<BossAbility> ready = attacks.stream().filter(a -> a.enabled() && a.canUse(fight)).toList();
        if (ready.size() > 1) ready = ready.stream().filter(a -> a != lastAttack).toList();
        if (ready.isEmpty()) return;
        BossAbility next = ready.get(ThreadLocalRandom.current().nextInt(ready.size()));
        attack = next;
        lastAttack = next;
        attackTicks = 0;
        fight.sound(next.sound());
        next.start(fight);
    }

    private void stopAttack(@NotNull BossFight fight) {
        BossAbility current = attack;
        attack = null;
        if (current != null) current.cancel(fight);
    }

    // ---- Endings ----

    private void collapse(@NotNull BossFight fight, @NotNull Mob boss) {
        endMoon(fight);
        frenzy.clear();
        frenzyChanged.run();
        fight.holdTarget(true);
        fight.setDamageMultiplier(Math.max(0, settings.stunDamagePercent) / 100.0);
        fight.announce(settings.reached, TagResolver.empty());
        fight.sound("ultimate-beaten");
        fight.animate("stun", 0);
        downTicks = 0;
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        BloodFx.splash(fight, middle, 20, 4.5);
        stars = new Orbit(fight.fx(), boss.getLocation(), Look.item(new ItemStack(Material.NETHER_STAR)), 4, 0.6f, 0.6f, 0.6f);
    }

    private boolean tickDown(@NotNull BossFight fight, @NotNull Mob boss) {
        downTicks++;
        // Without AI a mob floats, and the last hit may have caught him in the middle of a leap.
        if (!pinned && (boss.isOnGround() || downTicks > MAX_FALL_TICKS)) {
            pinned = true;
            fight.freeze(true);
            boss.setRotation(boss.getLocation().getYaw(), 60); // hangs his head
        }
        Orbit dizzy = stars;
        if (dizzy != null && downTicks % 2 == 0) {
            dizzy.update(boss.getLocation(), downTicks * 0.17, boss.getWidth() * 0.9, boss.getHeight() + 0.4 + 0.15 * Math.sin(downTicks * 0.2), 2);
        }
        if (downTicks < Math.max(1, settings.stunSeconds) * 20) return false;
        getUp(fight);
        enrage(fight);
        return true;
    }

    private void getUp(@NotNull BossFight fight) {
        downTicks = -1;
        pinned = false;
        Orbit dizzy = stars;
        stars = null;
        if (dizzy != null) dizzy.remove();
        fight.stopAnimation("stun");
        fight.setDamageMultiplier(1);
        fight.freeze(false);
        fight.holdTarget(false);
    }

    private void fail(@NotNull BossFight fight, @NotNull Mob boss) {
        endMoon(fight);
        frenzy.unlock(fightTicks.getAsLong());
        fight.heal(fight.maxHealth() * Math.max(0, settings.healPercent) / 100.0);
        double heal = settings.healPercent;
        fight.announce(settings.failed, Placeholder.unparsed("heal", heal == Math.floor(heal) ? String.valueOf((long) heal) : String.valueOf(heal)));
        fight.sound("ultimate-unbeaten");
        Location at = boss.getLocation();
        fight.fx().ring(at, 1, 17, 14, 0.8f, BloodFx.GLOW);
        BloodFx.veins(fight, at, 9, 12, 60);
        BloodFx.spikes(fight, at, 2, 11, 22, 2.8);
        enrage(fight);
    }

    private void enrage(@NotNull BossFight fight) {
        frenzy.loseOnlyHalf();
        BossesConfig.Enrage enrage = settings.enrage;
        fight.enrage(enrage.cooldownPercent, enrage.gapPercent, enrage.speedMultiplier);
        fight.announce(enrage.message, TagResolver.empty());
    }

    /** Stops counting and attacking, and takes the moon and the bar away. */
    private void endMoon(@NotNull BossFight fight) {
        counting = false;
        stopAttack(fight);
        hideBar();
        Location middle = sky;
        Orbit ring = halo;
        Piece ball = moon;
        sky = null;
        halo = null;
        moon = null;
        if (ring != null) ring.remove();
        if (ball != null) ball.remove();
        if (middle != null && !fight.isOver() && Bukkit.isOwnedByCurrentRegion(middle)) {
            fight.fx().burst(middle, 16, settings.moonSize * 1.6, BloodFx.THICK, BloodFx.DARK); // it falls apart
        }
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        endMoon(fight);
        frenzy.unlock(fightTicks.getAsLong()); // or he would stay at full Frenzy for the rest of the fight
        Mob boss = fight.boss();
        if (downTicks >= 0 && boss != null && boss.isValid()) getUp(fight);
    }

    // ---- Looks ----

    private void updateBar(@NotNull BossFight fight, int secondsLeft) {
        bar.progress((float) Math.clamp(dealt / goal, 0.0, 1.0));
        bar.name(MessageService.parse(settings.bar,
                Placeholder.unparsed("dealt", String.valueOf((long) Math.min(dealt, goal))),
                Placeholder.unparsed("goal", String.valueOf((long) Math.ceil(goal))),
                Placeholder.unparsed("time", String.valueOf(secondsLeft))));
        Set<UUID> near = new HashSet<>();
        for (Player player : fight.fighters(settings.range)) {
            near.add(player.getUniqueId());
            if (viewers.add(player.getUniqueId())) player.showBossBar(bar);
        }
        for (UUID id : viewers) {
            if (!near.contains(id)) hideFrom(id);
        }
    }

    /** Safe from any thread. */
    public void hideBar() {
        for (UUID id : viewers) hideFrom(id);
    }

    private void hideFrom(@NotNull UUID id) {
        viewers.remove(id);
        Player player = Bukkit.getPlayer(id);
        if (player != null) player.hideBossBar(bar);
    }

    /** The whole arena beats with his heart. */
    private static void heartbeat(@NotNull BossFight fight, @NotNull Location at) {
        fight.sound("blood-moon-heart", at);
        fight.fx().ring(at, 1, 12, 14, 0.4f, BloodFx.GLOW);
        BloodFx.veins(fight, at, 6, 10, 22);
        fight.ground().shake(at, 9, 0.35, 20);
    }

    private void raiseMoon(@NotNull BossFight fight, @NotNull Mob boss) {
        Material block = Material.matchMaterial(settings.moonBlock);
        if (block == null || !block.isBlock() || block.isAir()) return;
        Location middle = boss.getLocation().add(0, Math.max(1, settings.moonHeight), 0);
        middle.setYaw(0);
        middle.setPitch(0);
        sky = middle;
        Piece ball = fight.fx().lasting(middle, Look.bright(block), moonAt(0, 0.01f));
        moon = ball;
        Display display = ball.display();
        if (display == null) return;
        display.setViewRange(3);
        ball.to(MOON_TICKS - 2, moonAt(0, moonSize()));
        halo = new Orbit(fight.fx(), middle, BloodFx.GLASS, 10, moonSize() * 0.35f, moonSize() * 0.12f, moonSize() * 0.12f);
        halo.setUp(splinters -> splinters.forEach(splinter -> splinter.setViewRange(3)));
    }

    private void turnMoon(int ticks) {
        Orbit ring = halo;
        Location middle = sky;
        if (ring != null && middle != null) ring.update(middle, ticks * 0.03, moonSize() * 1.3, 0.3 * Math.sin(ticks * 0.05), 5);
        Display display = moon == null ? null : moon.display();
        // It beats along with his heart.
        float beat = ticks % 40 == 0 ? 1.12f : 1;
        if (display != null && ticks >= MOON_TICKS) Piece.animate(display, 5, moonAt(ticks * 0.015f, moonSize() * beat));
    }

    private float moonSize() {
        return (float) Math.max(0.1, settings.moonSize);
    }

    /** A cube tilted onto its corner, turning around its own middle. */
    private static @NotNull Transformation moonAt(float turn, float size) {
        return Pose.block(0, 0, 0, size, size, size, new Quaternionf().rotateY(turn).rotateX(0.6f).rotateZ(0.6f));
    }
}
