package net.playjfg.bosses.reaver.ability;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.reaver.Frenzy;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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

    private @Nullable BlockDisplay moon;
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
        Location at = boss.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_WITHER_SPAWN, 2f, 1.4f);
        at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_ROAR, 3f, 0.6f);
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
        if (ticks % 5 == 0) redSky(fight);
        if (ticks % MOON_TICKS == 0) turnMoon(ticks);
        if (ticks % 40 == 0) boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 3f, 0.8f);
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
        fight.animate("stun", 0);
        downTicks = 0;
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        middle.getWorld().playSound(middle, Sound.ENTITY_RAVAGER_STUNNED, 3f, 0.7f);
        DisplayFx.debris(fight, middle, Material.REDSTONE_BLOCK.createBlockData(), 14, 3.5);
    }

    private boolean tickDown(@NotNull BossFight fight, @NotNull Mob boss) {
        downTicks++;
        // Without AI a mob floats, and the last hit may have caught him in the middle of a leap.
        if (!pinned && (boss.isOnGround() || downTicks > MAX_FALL_TICKS)) {
            pinned = true;
            fight.freeze(true);
            boss.setRotation(boss.getLocation().getYaw(), 60); // hangs his head
        }
        if (downTicks % 4 == 0) {
            Location head = boss.getLocation().add(0, boss.getHeight() + 0.3, 0);
            for (int i = 0; i < 3; i++) {
                double angle = downTicks * 0.3 + Math.PI * 2 / 3 * i;
                head.getWorld().spawnParticle(Particle.DUST, head.clone().add(Math.cos(angle), 0, Math.sin(angle)), 1, 0, 0, 0, 0, Fx.BLOOD);
            }
        }
        if (downTicks < Math.max(1, settings.stunSeconds) * 20) return false;
        getUp(fight);
        enrage(fight);
        return true;
    }

    private void getUp(@NotNull BossFight fight) {
        downTicks = -1;
        pinned = false;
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
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 2f, 0.6f);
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
        BlockDisplay display = moon;
        moon = null;
        if (display != null) fight.removeLater(display, 0);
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

    private void redSky(@NotNull BossFight fight) {
        for (Player player : fight.fighters(settings.range)) {
            Location around = player.getLocation().add(0, 3, 0);
            player.spawnParticle(Particle.CRIMSON_SPORE, around, 30, 6, 3, 6, 0);
            player.spawnParticle(Particle.DUST, around, 8, 6, 3, 6, 0, Fx.BLOOD);
        }
    }

    private void raiseMoon(@NotNull BossFight fight, @NotNull Mob boss) {
        Material block = Material.matchMaterial(settings.moonBlock);
        if (!fight.settings().visuals().enabled || block == null || !block.isBlock() || block.isAir()) return;
        Location sky = boss.getLocation().add(0, Math.max(1, settings.moonHeight), 0);
        sky.setYaw(0);
        sky.setPitch(0);
        BlockDisplay display = fight.spawnTracked(sky, BlockDisplay.class, d -> {
            d.setBlock(block.createBlockData());
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(3);
            d.setTransformation(moonAt(0, 0.01f));
        });
        moon = display;
        if (display == null) return;
        float size = (float) Math.max(0.1, settings.moonSize);
        display.getScheduler().runDelayed(fight.plugin(), t -> DisplayFx.animate(display, MOON_TICKS - 2, moonAt(0, size)), null, 1L);
    }

    private void turnMoon(int ticks) {
        BlockDisplay display = moon;
        if (display != null) DisplayFx.animate(display, MOON_TICKS, moonAt(ticks * 0.015f, (float) Math.max(0.1, settings.moonSize)));
    }

    /** A cube tilted onto its corner, turning around its own middle. */
    private static @NotNull Transformation moonAt(float turn, float size) {
        Quaternionf rotation = new Quaternionf().rotateY(turn).rotateX(0.6f).rotateZ(0.6f);
        Vector3f corner = rotation.transform(new Vector3f(-size / 2, -size / 2, -size / 2));
        return new Transformation(corner, rotation, new Vector3f(size, size, size), new Quaternionf());
    }
}
