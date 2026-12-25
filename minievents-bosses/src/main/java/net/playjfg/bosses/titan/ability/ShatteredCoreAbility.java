package net.playjfg.bosses.titan.ability;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.titan.TitanSpawners;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The ultimate, fired once at the health threshold.
 *
 * 1. Break: the boss freezes, can't be hurt, and cracks apart while a ring of chunks tightens around it.
 * 2. Fragments: the boss vanishes and its core flies out as glowing fragments around the arena.
 *    Each has a real (invisible) hitbox with its own health. Iron Rain falls and loot spawners appear.
 * 3a. Every fragment destroyed in time: the boss reappears stunned and takes extra damage for a while.
 * 3b. Time runs out: surviving fragments fly back and the boss heals for each one.
 * Either way it is enraged afterwards.
 */
public final class ShatteredCoreAbility implements BossAbility {

    private enum Phase { BREAK, FRAGMENTS, STUN, REFORM }

    private static final int FLY_OUT_TICKS = 10;
    private static final int REFORM_TICKS = 12;

    private final BossesConfig.Titan config;
    private final BossesConfig.ShatteredCore settings;

    private Phase phase;
    private int phaseTicks;
    private Location center;
    private @Nullable Orbit cracks;
    /** The light that's left where he stood. */
    private @Nullable Orbit core;
    private @Nullable Orbit stars;
    private final List<Fragment> fragments = new ArrayList<>();
    private int totalFragments;
    private @Nullable IronRainAbility rain;
    private int rainTicks;
    private boolean rainDone;

    /** One core fragment: an invisible slime for the hitbox, a glowing block display for the look. */
    private static final class Fragment {
        final Slime hitbox;
        final BlockDisplay look;
        final float size;

        Fragment(Slime hitbox, BlockDisplay look, float size) {
            this.hitbox = hitbox;
            this.look = look;
            this.size = size;
        }

        boolean alive() {
            return hitbox.isValid() && !hitbox.isDead();
        }
    }

    public ShatteredCoreAbility(@NotNull BossesConfig.Titan config) {
        this.config = config;
        this.settings = config.shatteredCore;
    }

    @Override public @NotNull String id() { return "shattered-core"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return 0; }
    @Override public @Nullable String message() { return settings.message; }

    // ---- Start: break apart ----

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        center = boss.getLocation();
        fragments.clear();
        rain = null;
        rainDone = false;
        enter(Phase.BREAK);

        fight.freeze(true);
        fight.setInvulnerable(true);
        boss.setGlowing(true);
        fight.animate("break", Math.max(1, settings.breakTicks));
        fight.roar();
        cracks = new Orbit(fight.fx(), center, TitaniumFx.IRON, 8, 0.6f, 0.6f, 0.6f);
        // The arena comes apart with him: everything around him floats up until he bursts.
        fight.ground().rocks(center, 3, 11, 14, 3.5, Math.max(1, settings.breakTicks) - 12);
        fight.ground().cracks(center, 7, 9, settings.breakTicks + 40, TitaniumFx.CRACK, TitaniumFx.ENERGY);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null || center == null) return true;
        phaseTicks++;
        return switch (phase) {
            case BREAK -> tickBreak(fight, boss);
            case FRAGMENTS -> tickFragments(fight, boss);
            case STUN -> tickStun(fight, boss);
            case REFORM -> tickReform(fight, boss);
        };
    }

    private void enter(@NotNull Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private boolean tickBreak(@NotNull BossFight fight, @NotNull Mob boss) {
        int breakTicks = Math.max(1, settings.breakTicks);
        double progress = (double) phaseTicks / breakTicks;
        double height = boss.getHeight();

        Orbit orbit = cracks;
        if (orbit != null && phaseTicks % 2 == 0) {
            orbit.update(center, phaseTicks * 0.3, boss.getWidth() * (2.0 - progress * 1.4), height * (0.2 + progress * 0.5), 2);
        }
        if (phaseTicks % 4 == 0) {
            fight.fx().sparks(center.clone().add(0, height * 0.5, 0), 4, 2 + progress * 2, TitaniumFx.ENERGY, TitaniumFx.IRON);
        }
        if (phaseTicks % 10 == 0) {
            fight.sound("shattered-core-crack", center, 0.7 + 0.5 * progress);
            fight.fx().ring(center, 1, 5 + 4 * progress, 8, 0.3f, TitaniumFx.ENERGY);
            fight.ground().shake(center, 6, 0.2 + 0.4 * progress, 14);
        }
        if (phaseTicks < breakTicks) return false;

        // Shatter.
        if (orbit != null) orbit.remove();
        cracks = null;
        boss.setGlowing(false);
        fight.setHidden(true);
        fight.sound("shattered-core-burst", center);
        TitaniumFx.shatter(fight, center, height);
        spawnFragments(fight, height);
        if (settings.lootSpawners.enabled) dropSpawners(fight);
        core = new Orbit(fight.fx(), center, TitaniumFx.LIGHT, 5, 0.3f, 0.5f, 0.3f);
        rain = new IronRainAbility(settings.ironRain);
        fight.sound(rain.sound(), center);
        rain.start(fight);
        rainTicks = 0;

        if (fragments.isEmpty()) {
            // Nowhere to put them (for example, in the air): skip straight to the stun.
            stunStart(fight, boss);
            return false;
        }
        enter(Phase.FRAGMENTS);
        return false;
    }

    private void dropSpawners(@NotNull BossFight fight) {
        List<Location> placed = TitanSpawners.place(fight.plugin(), settings.lootSpawners, center, fight.fixedPoints("spawner"));
        if (placed.isEmpty()) return;
        fight.announce(settings.lootSpawners.message, TagResolver.empty());
        for (Location spot : placed) {
            fight.sound("spawner", spot);
            fight.fx().beam(spot, 14, 0.7f, 14, TitaniumFx.GLASS, TitaniumFx.LIGHT);
            fight.fx().burst(spot.clone().add(0, 0.5, 0), 6, 1.8, TitaniumFx.IRON, TitaniumFx.BARS);
        }
    }

    // ---- Fragments ----

    private void spawnFragments(@NotNull BossFight fight, double bossHeight) {
        int count = Math.max(1, settings.fragmentCount);
        float size = (float) Math.max(0.5, settings.fragmentSize);
        BlockData look = block(settings.fragmentBlock);
        Color glow = color(settings.glowColor);
        Location core = center.clone().add(0, bossHeight * 0.5, 0);
        ThreadLocalRandom random = ThreadLocalRandom.current();

        // Fixed spots from /boss setpoint win over random ones.
        List<Location> fixed = new ArrayList<>(fight.fixedPoints("fragment"));
        Collections.shuffle(fixed);
        if (!fixed.isEmpty()) count = Math.min(count, fixed.size());

        for (int i = 0; i < count; i++) {
            Location spot = null;
            if (!fixed.isEmpty()) {
                Location at = fixed.get(i);
                if (Bukkit.isOwnedByCurrentRegion(at)) spot = at.clone();
            } else {
                for (int attempt = 0; attempt < 8 && spot == null; attempt++) {
                    double angle = (Math.PI * 2 / count) * i + random.nextDouble(-0.4, 0.4);
                    double distance = random.nextDouble(Math.max(2, settings.minDistance), Math.max(settings.minDistance + 0.1, settings.maxDistance));
                    spot = Ground.at(center.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), 3, 5);
                    if (spot != null && !spot.clone().add(0, 1.5, 0).getBlock().isPassable()) spot = null; // no room for it
                }
            }
            if (spot == null) continue;
            Location base = spot.add(0, 0.6, 0);

            Slime hitbox = fight.spawnTracked(base, Slime.class, slime -> {
                slime.setSize(1);
                slime.setAI(false);
                slime.setGravity(false);
                slime.setInvisible(true);
                slime.setSilent(true);
                slime.setCollidable(false);
                BossFight.setAttribute(slime, Attribute.SCALE, size / 0.52);
                BossFight.setAttribute(slime, Attribute.MAX_HEALTH, Math.max(1, settings.fragmentHealth));
                slime.setHealth(Math.max(1, settings.fragmentHealth));
                slime.getPersistentDataContainer().set(BossFight.OBJECT_TAG, PersistentDataType.BYTE, (byte) 1);
                BossFight.setHealthName(slime, settings.fragmentNameTag);
            });
            if (hitbox == null) continue;

            // The look starts at the boss's core and flies out to its spot.
            Vector3f fromCore = new Vector3f(
                    (float) (core.getX() - base.getX()), (float) (core.getY() - base.getY()), (float) (core.getZ() - base.getZ()));
            BlockDisplay display = fight.spawnTracked(base, BlockDisplay.class, d -> {
                d.setBlock(look);
                d.setGlowing(true);
                d.setGlowColorOverride(glow);
                d.setTransformation(cubeAt(fromCore, size, 0));
            });
            if (display == null) {
                fight.removeLater(hitbox, 0);
                continue;
            }
            display.getScheduler().runDelayed(fight.plugin(),
                    t -> Piece.animate(display, FLY_OUT_TICKS, cubeAt(new Vector3f(), size, 1f)), null, 1L);
            fragments.add(new Fragment(hitbox, display, size));
        }
        totalFragments = fragments.size();
    }

    private boolean tickFragments(@NotNull BossFight fight, @NotNull Mob boss) {
        tickRain(fight);
        Location heart = center.clone().add(0, boss.getHeight() * 0.5, 0);
        Orbit light = core;
        if (light != null && phaseTicks % 2 == 0) light.update(heart, phaseTicks * 0.15, 0.7 + 0.25 * Math.sin(phaseTicks * 0.2), 0, 2);
        if (phaseTicks % 40 == 20) {
            fight.ground().rocks(center, 3, 13, 7, 3, 24);
            fight.ground().shake(center, 9, 0.3, 24);
        }
        Iterator<Fragment> it = fragments.iterator();
        while (it.hasNext()) {
            Fragment fragment = it.next();
            if (fragment.alive()) continue;
            it.remove();
            destroyed(fight, fragment);
        }

        // Spin and bob once they've landed; tether each one to where the core was.
        if (phaseTicks > FLY_OUT_TICKS && phaseTicks % 10 == 0) {
            for (Fragment fragment : fragments) {
                float bob = (phaseTicks / 10) % 2 == 0 ? 0.25f : 0f;
                Piece.animate(fragment.look, 10, cubeAt(new Vector3f(0, bob, 0), fragment.size, phaseTicks * 0.08f));
            }
        }
        if (phaseTicks > FLY_OUT_TICKS && phaseTicks % 3 == 0) {
            // His power flows back to him, piece by piece.
            for (Fragment fragment : fragments) {
                fight.fx().fly(fragment.look.getLocation().add(0, fragment.size / 2, 0), heart, 12, 0.32f, TitaniumFx.ENERGY);
            }
        }

        int timeLeft = Math.max(0, settings.durationSeconds * 20 - phaseTicks);
        if (phaseTicks % 10 == 1) actionBar(fight, (timeLeft + 19) / 20);

        if (fragments.isEmpty()) {
            fight.announce(settings.allDestroyed, TagResolver.empty());
            stunStart(fight, boss);
            return false;
        }
        if (timeLeft <= 0) {
            reformStart(fight, boss);
        }
        return false;
    }

    private void destroyed(@NotNull BossFight fight, @NotNull Fragment fragment) {
        Location at = fragment.look.getLocation().add(0, fragment.size / 2, 0);
        fight.sound("shattered-core-fragment", at);
        fight.fx().flash(at, fragment.size * 1.6f, TitaniumFx.LIGHT, TitaniumFx.ENERGY);
        fight.fx().sparks(at, 12, 3, TitaniumFx.ENERGY);
        fight.fx().burst(at, 10, 2.6, Look.of(fragment.look.getBlock()));
        fight.removeLater(fragment.look, 0);

        Player killer = fragment.hitbox.getKiller();
        fight.announce(settings.fragmentDestroyed, TagResolver.resolver(
                Placeholder.unparsed("player", killer != null ? killer.getName() : "Someone"),
                Placeholder.unparsed("left", String.valueOf(fragments.size()))));
    }

    private void actionBar(@NotNull BossFight fight, int secondsLeft) {
        if (settings.actionBar == null || settings.actionBar.isBlank()) return;
        Component text = MessageService.parse(settings.actionBar,
                Placeholder.unparsed("left", String.valueOf(fragments.size())),
                Placeholder.unparsed("total", String.valueOf(totalFragments)),
                Placeholder.unparsed("time", String.valueOf(secondsLeft)));
        for (Player player : fight.fighters(Math.max(16, config.boss.barRadius))) player.sendActionBar(text);
    }

    private void tickRain(@NotNull BossFight fight) {
        IronRainAbility current = rain;
        if (current == null || rainDone) return;
        rainTicks++;
        rainDone = current.tick(fight, rainTicks);
    }

    // ---- Ending: stun or reform ----

    private void stunStart(@NotNull BossFight fight, @NotNull Mob boss) {
        stopRain(fight);
        fight.animate("stun", 0);
        fight.setHidden(false);
        fight.setInvulnerable(false);
        fight.setDamageMultiplier(Math.max(0, settings.stunDamagePercent) / 100.0);
        removeCore();
        fight.sound("ultimate-beaten");
        fight.fx().burst(boss.getLocation().add(0, boss.getHeight() * 0.5, 0), 12, 3, TitaniumFx.IRON, TitaniumFx.PLATE);
        stars = new Orbit(fight.fx(), boss.getLocation(), Look.item(new ItemStack(Material.NETHER_STAR)), 4, 0.6f, 0.6f, 0.6f);
        enter(Phase.STUN);
    }

    private void removeCore() {
        Orbit light = core, dizzy = stars;
        core = stars = null;
        if (light != null) light.remove();
        if (dizzy != null) dizzy.remove();
    }

    private boolean tickStun(@NotNull BossFight fight, @NotNull Mob boss) {
        Orbit dizzy = stars;
        if (dizzy != null && phaseTicks % 2 == 0) {
            dizzy.update(boss.getLocation(), phaseTicks * 0.17, boss.getWidth() * 0.6, boss.getHeight() + 0.4 + 0.15 * Math.sin(phaseTicks * 0.2), 2);
        }
        if (phaseTicks < Math.max(1, settings.stunSeconds) * 20) return false;
        finish(fight);
        return true;
    }

    private void reformStart(@NotNull BossFight fight, @NotNull Mob boss) {
        stopRain(fight);
        Location core = center.clone().add(0, boss.getHeight() * 0.5, 0);
        for (Fragment fragment : fragments) {
            Location base = fragment.look.getLocation();
            Vector3f toCore = new Vector3f(
                    (float) (core.getX() - base.getX()), (float) (core.getY() - base.getY()), (float) (core.getZ() - base.getZ()));
            Piece.animate(fragment.look, REFORM_TICKS, cubeAt(toCore, fragment.size * 0.5f, 3f));
            fight.removeLater(fragment.hitbox, 0);
            fight.removeLater(fragment.look, REFORM_TICKS + 1L);
        }
        fight.sound("shattered-core-reform", center);
        fight.fx().ring(center, 11, 1, REFORM_TICKS, 0.5f, TitaniumFx.ENERGY);
        enter(Phase.REFORM);
    }

    private boolean tickReform(@NotNull BossFight fight, @NotNull Mob boss) {
        if (phaseTicks < REFORM_TICKS) return false;

        double percent = fragments.size() * Math.max(0, settings.healPercentPerFragment);
        fight.heal(fight.maxHealth() * percent / 100.0);
        fragments.clear();
        fight.setHidden(false);
        fight.setInvulnerable(false);
        removeCore();
        Location middle = boss.getLocation().add(0, boss.getHeight() * 0.5, 0);
        fight.fx().flash(middle, (float) boss.getHeight() * 1.2f, TitaniumFx.LIGHT, TitaniumFx.GLASS);
        fight.fx().sparks(middle, 22, 5, TitaniumFx.ENERGY, TitaniumFx.LIGHT);
        fight.announce(settings.reformed, Placeholder.unparsed("heal", trim(percent)));
        fight.sound("ultimate-unbeaten");
        finish(fight);
        return true;
    }

    /** Back to normal fighting, now enraged. */
    private void finish(@NotNull BossFight fight) {
        fight.stopAnimation("break");
        fight.stopAnimation("stun");
        removeCore();
        fight.setDamageMultiplier(1);
        fight.freeze(false);
        BossesConfig.Enrage enrage = settings.enrage;
        fight.enrage(enrage.cooldownPercent, enrage.gapPercent, enrage.speedMultiplier);
        fight.announce(enrage.message, TagResolver.empty());
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.stopAnimation("break");
        fight.stopAnimation("stun");
        Orbit orbit = cracks;
        cracks = null;
        if (orbit != null) orbit.remove();
        removeCore();
        stopRain(fight);
        for (Fragment fragment : fragments) {
            fight.removeLater(fragment.hitbox, 0);
            fight.removeLater(fragment.look, 0);
        }
        fragments.clear();
        fight.setDamageMultiplier(1);
        fight.setInvulnerable(false);
        fight.setHidden(false);
        fight.freeze(false);
    }

    private void stopRain(@NotNull BossFight fight) {
        IronRainAbility current = rain;
        rain = null;
        if (current != null) current.cancel(fight);
    }

    // ---- Helpers ----

    /** A cube of this size, turned by spin around its own vertical axis, whose bottom-center sits at the offset. */
    private static @NotNull Transformation cubeAt(@NotNull Vector3f offset, float size, float spin) {
        return Pose.standing(offset.x, offset.y, offset.z, size, size, size, new Quaternionf().rotationY(spin));
    }

    private static @NotNull BlockData block(@NotNull String name) {
        Material material = Material.matchMaterial(name);
        return (material != null && material.isBlock() ? material : Material.IRON_BLOCK).createBlockData();
    }

    private static @NotNull Color color(@NotNull String hex) {
        try {
            return Color.fromRGB(Integer.parseInt(hex.replace("#", "").trim(), 16));
        } catch (RuntimeException ex) {
            return Color.fromRGB(0x7FD4FF);
        }
    }

    private static @NotNull String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.format("%.1f", value);
    }
}
