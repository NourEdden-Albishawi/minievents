package net.playjfg.bosses.beastmaster.ability;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

/**
 * The ultimate. Lines of ghost ravagers cross the arena, each with one safe gap and one golden ravager next to it,
 * while the rider and the beast keep fighting. Enough golden hits stun whoever is alive; otherwise they heal.
 */
public final class StampedeAbility implements BossAbility {

    /** A strip shorter than this is left out, for example between two walls. */
    private static final int MIN_LENGTH = 5;
    /** Without AI a mob floats, so the stun waits for the ground, but not longer than this. */
    private static final int MAX_FALL_TICKS = 30;

    private final BossesConfig.Stampede settings;
    private final List<BossAbility> attacks;

    private final BossBar bar = BossBar.bossBar(Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();

    private final List<Line> lines = new ArrayList<>();
    private @Nullable BossAbility attack;
    private int attackTicks;
    private int nextAttackAt;
    private int struck;
    /** True while a ghost is hitting players, so the death message names the stampede. */
    private boolean trampling;
    /** Ticks since they were stunned, or -1 before that. */
    private int stunTicks = -1;
    private @Nullable Orbit stars;

    /** @param attacks normal attacks that go on during it, without their cooldowns */
    public StampedeAbility(@NotNull BossesConfig.Stampede settings, @NotNull List<BossAbility> attacks) {
        this.settings = settings;
        this.attacks = attacks;
    }

    @Override public @NotNull String id() { return "stampede"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return 0; }

    @Override
    public @Nullable String message() {
        return settings.message == null ? null : settings.message.replace("<needed>", String.valueOf(needed()));
    }

    @Override
    public @NotNull String hitCause() {
        BossAbility current = attack;
        return trampling || current == null ? id() : current.hitCause();
    }

    private int needed() {
        return Math.max(1, settings.goldenHits);
    }

    @Override
    public void start(@NotNull BossFight fight) {
        struck = 0;
        stunTicks = -1;
        nextAttackAt = 40;
        fight.animateBoth("roar");
        fight.roar();
        Mob boss = fight.boss();
        if (boss == null) return;
        BeastFx.blast(fight, boss.getLocation(), 13, BeastFx.AMBER);
        fight.ground().cracks(boss.getLocation(), 8, 11, 80, BeastFx.DIRT, BeastFx.AMBER);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) {
            cancel(fight);
            return true;
        }
        if (stunTicks >= 0) return tickStun(fight, boss);

        int duration = Math.max(1, settings.durationSeconds) * 20;
        int every = Math.max(10, (int) Math.round(settings.lineSeconds * 20));
        if (ticks % every == 1 && ticks <= duration - every / 2) startLine(fight, boss.getLocation());
        if (ticks % 20 == 10) fight.ground().shake(boss.getLocation(), 11, 0.3, 14); // the herd comes closer

        lines.removeIf(line -> line.tick(fight));
        if (struck >= needed()) {
            stun(fight, boss);
            return false;
        }
        if (ticks >= duration && lines.isEmpty()) {
            fail(fight, boss);
            return true;
        }
        if (ticks % 5 == 1) updateBar(fight, Math.max(0, duration - ticks + 19) / 20);
        tickAttack(fight, ticks);
        return false;
    }

    // ---- Lines ----

    /** Strips side by side through the middle of the fight, one of them left empty. */
    private void startLine(@NotNull BossFight fight, @NotNull Location middle) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2);
        Vector direction = new Vector(Math.cos(angle), 0, Math.sin(angle));
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        int count = Math.clamp(settings.lanes, 3, 15);
        // Strips without room, like one inside a wall, stay null.
        Lane[] strips = new Lane[count];
        for (int i = 0; i < count; i++) {
            Location through = middle.clone().add(side.clone().multiply((i - (count - 1) / 2.0) * settings.laneWidth));
            Lane lane = Lane.through(through, direction, settings.length, settings.laneWidth);
            if (lane != null && lane.length() >= MIN_LENGTH) strips[i] = lane;
        }
        // Rather not one of the outer strips, so the gap is close to the fight.
        int gap = pick(strips, count / 3, count - count / 3);
        if (gap < 0) gap = pick(strips, 0, count);
        if (gap < 0) return;
        int gold = random.nextBoolean() ? pick(strips, gap + 1, gap + 2) : pick(strips, gap - 1, gap);
        if (gold < 0) gold = pick(strips, Math.max(0, gap - 1), gap);
        if (gold < 0) gold = pick(strips, gap + 1, gap + 2);

        Line line = new Line();
        for (int i = 0; i < count; i++) {
            if (strips[i] != null && i != gap) line.lanes.add(strips[i]);
        }
        line.gap = strips[gap];
        line.goldLane = gold < 0 ? null : strips[gold];
        lines.add(line);
        fight.sound("stampede-line", middle);
    }

    /** A random usable strip from {@code from} up to but not including {@code to}, or -1. */
    static int pick(@Nullable Object @NotNull [] strips, int from, int to) {
        int[] usable = IntStream.range(Math.max(0, from), Math.min(strips.length, to)).filter(i -> strips[i] != null).toArray();
        return usable.length == 0 ? -1 : usable[ThreadLocalRandom.current().nextInt(usable.length)];
    }

    /** One line: marked first, then all of its ghosts run at once. */
    private final class Line {
        private final List<Lane> lanes = new ArrayList<>();
        private final List<GhostRavager> ghosts = new ArrayList<>();
        private final Set<UUID> hit = new HashSet<>();
        private @Nullable Lane gap;
        private @Nullable Lane goldLane;
        private int age;

        /** @return true once every ghost is gone */
        private boolean tick(@NotNull BossFight fight) {
            int windup = Math.max(1, settings.windupTicks);
            if (age++ == 0) {
                if (gap != null) gap.draw(fight, windup, BeastFx.GREEN);
                for (Lane lane : lanes) {
                    lane.draw(fight, windup, BeastFx.DANGER);
                    GhostRavager ghost = GhostRavager.spawn(fight, lane, settings.scale, lane == goldLane);
                    if (ghost != null) ghosts.add(ghost);
                }
            }
            ghosts.removeIf(ghost -> {
                if (!ghost.wasStruck()) return false;
                struck(fight, ghost);
                return true;
            });

            if (age <= windup) {
                if (age % 5 == 0) ghosts.forEach(GhostRavager::idle);
                return ghosts.isEmpty();
            }
            double speed = Math.clamp(settings.speed, 0.2, 3);
            List<Player> players = fight.fighters(settings.range);
            trampling = true;
            try {
                for (GhostRavager ghost : ghosts) ghost.trample(fight, players, hit, settings.damage, settings.knockback);
            } finally {
                trampling = false;
            }
            ghosts.removeIf(ghost -> {
                if (!ghost.run(speed)) return false;
                ghost.vanish(fight);
                return true;
            });
            if (age % 5 == 1 && !ghosts.isEmpty()) fight.sound("stampede-run", ghosts.get(ghosts.size() / 2).location());
            return ghosts.isEmpty();
        }

        private void clear(@NotNull BossFight fight) {
            for (GhostRavager ghost : ghosts) ghost.vanish(fight);
            ghosts.clear();
        }
    }

    private void struck(@NotNull BossFight fight, @NotNull GhostRavager ghost) {
        struck++;
        ghost.vanish(fight);
        Location at = ghost.location().add(0, 1.5, 0);
        if (Bukkit.isOwnedByCurrentRegion(at)) {
            fight.sound("stampede-golden", at, 0.85 + 0.12 * struck);
            fight.fx().flash(at, 2.4f, BeastFx.GOLD, BeastFx.GLINT);
            fight.fx().beam(ghost.location(), 20, 0.9f, 16, BeastFx.AMBER, BeastFx.GOLD);
            fight.fx().burst(at, 14, 3, 3, BeastFx.GOLD, Look.item(new ItemStack(Material.GOLD_NUGGET)));
        }
        fight.announce(settings.goldenHit, TagResolver.resolver(
                Placeholder.unparsed("hits", String.valueOf(Math.min(struck, needed()))),
                Placeholder.unparsed("needed", String.valueOf(needed()))));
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
        if (ready.isEmpty()) return;
        BossAbility next = ready.get(ThreadLocalRandom.current().nextInt(ready.size()));
        attack = next;
        attackTicks = 0;
        fight.sound(next.sound());
        next.start(fight);
    }

    // ---- Endings ----

    private void stun(@NotNull BossFight fight, @NotNull Mob boss) {
        endLines(fight);
        fight.holdTarget(true);
        fight.setDamageMultiplier(Math.max(0, settings.stunDamagePercent) / 100.0);
        fight.announce(settings.reached, TagResolver.empty());
        fight.animateBoth("stun");
        stunTicks = 0;
        fight.sound("ultimate-beaten");
        BeastFx.hooves(fight, boss.getLocation(), 12, 3);
        stars = new Orbit(fight.fx(), boss.getLocation(), Look.item(new ItemStack(Material.NETHER_STAR)), 4, 0.7f, 0.7f, 0.7f);
    }

    private boolean tickStun(@NotNull BossFight fight, @NotNull Mob boss) {
        stunTicks++;
        // Checked every tick: if one of them dies now, the other one takes over awake.
        if (boss.hasAI()) {
            boss.getPathfinder().stopPathfinding();
            if (boss.isOnGround() || stunTicks > MAX_FALL_TICKS) fight.freeze(true);
        }
        Orbit dizzy = stars;
        if (dizzy != null && stunTicks % 2 == 0) {
            dizzy.update(boss.getLocation(), stunTicks * 0.17, boss.getWidth() * 0.6, boss.getHeight() + 0.5 + 0.15 * Math.sin(stunTicks * 0.2), 2);
        }
        if (stunTicks < Math.max(1, settings.stunSeconds) * 20) return false;
        wakeUp(fight);
        enrage(fight);
        return true;
    }

    private void wakeUp(@NotNull BossFight fight) {
        stunTicks = -1;
        removeStars();
        fight.stopBoth("stun");
        fight.setDamageMultiplier(1);
        fight.freeze(false);
        fight.holdTarget(false);
    }

    private void fail(@NotNull BossFight fight, @NotNull Mob boss) {
        endLines(fight);
        fight.heal(fight.maxHealth() * Math.max(0, settings.healPercent) / 100.0);
        double heal = settings.healPercent;
        fight.announce(settings.failed, Placeholder.unparsed("heal", heal == Math.floor(heal) ? String.valueOf((long) heal) : String.valueOf(heal)));
        fight.sound("ultimate-unbeaten");
        BeastFx.blast(fight, boss.getLocation(), 16, BeastFx.RAGE);
        enrage(fight);
    }

    private void removeStars() {
        Orbit dizzy = stars;
        stars = null;
        if (dizzy != null) dizzy.remove();
    }

    private void enrage(@NotNull BossFight fight) {
        BossesConfig.Enrage enrage = settings.enrage;
        fight.enrage(enrage.cooldownPercent, enrage.gapPercent, enrage.speedMultiplier);
        fight.announce(enrage.message, TagResolver.empty());
    }

    private void endLines(@NotNull BossFight fight) {
        BossAbility current = attack;
        attack = null;
        if (current != null) current.cancel(fight);
        for (Line line : lines) line.clear(fight);
        lines.clear();
        removeStars();
        hideBar();
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        endLines(fight);
        Mob boss = fight.boss();
        if (stunTicks >= 0 && boss != null && boss.isValid()) wakeUp(fight);
    }

    // ---- Bar ----

    private void updateBar(@NotNull BossFight fight, int secondsLeft) {
        bar.progress((float) Math.clamp((double) struck / needed(), 0.0, 1.0));
        bar.name(MessageService.parse(settings.bar,
                Placeholder.unparsed("hits", String.valueOf(struck)),
                Placeholder.unparsed("needed", String.valueOf(needed())),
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
}
