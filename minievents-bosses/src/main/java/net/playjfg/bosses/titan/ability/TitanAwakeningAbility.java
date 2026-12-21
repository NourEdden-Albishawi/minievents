package net.playjfg.bosses.titan.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.titan.TitanEvent;
import net.playjfg.bosses.titan.TitanSpawners;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.IronGolem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The super ability, fired once at the health threshold. Runs its steps one after another:
 * roar (invulnerable) -> Magnetic Pull -> Earthquakes -> loot spawners + Iron Rain -> enrage.
 */
public final class TitanAwakeningAbility implements TitanAbility {

    private final BossesConfig.Titan config;
    private final List<TitanAbility> steps = new ArrayList<>();
    private int index;
    private int stepTicks;

    public TitanAwakeningAbility(@NotNull BossesConfig.Titan config) {
        this.config = config;
    }

    @Override public @NotNull String id() { return "titan-awakening"; }
    @Override public boolean enabled() { return config.awakening.enabled; }
    @Override public int cooldownSeconds() { return 0; }
    @Override public @Nullable String message() { return config.awakening.message; }

    @Override
    public void start(@NotNull TitanEvent fight) {
        BossesConfig.Awakening settings = config.awakening;
        steps.clear();
        steps.add(new Roar(settings.windupTicks));
        steps.add(new MagneticPullAbility(config.abilities.magneticPull, settings.pullRadius));
        if (settings.quakeRadii != null) {
            for (Double radius : settings.quakeRadii) {
                if (radius != null && radius > 0) {
                    steps.add(new EarthquakeAbility(config.abilities.earthquake, radius, settings.quakeWindupTicks));
                }
            }
        }
        steps.add(new Instant("loot-spawners", f -> placeSpawners(f, settings.lootSpawners)));
        steps.add(new IronRainAbility(settings.ironRain));
        steps.add(new Instant("enrage", f -> {
            f.enrage(settings.enrage.cooldownPercent, settings.enrage.gapPercent, settings.enrage.speedMultiplier);
            f.announce(settings.enrage.message, TagResolver.empty());
        }));

        index = 0;
        stepTicks = 0;
        steps.getFirst().start(fight);
    }

    @Override
    public boolean tick(@NotNull TitanEvent fight, int ticks) {
        if (index >= steps.size()) return true;
        stepTicks++;
        if (!steps.get(index).tick(fight, stepTicks)) return false;

        index++;
        stepTicks = 0;
        if (index >= steps.size()) return true;
        steps.get(index).start(fight);
        return false;
    }

    @Override
    public void cancel(@NotNull TitanEvent fight) {
        if (index < steps.size()) steps.get(index).cancel(fight);
        fight.setInvulnerable(false);
        fight.freeze(false);
    }

    private static void placeSpawners(@NotNull TitanEvent fight, @NotNull BossesConfig.LootSpawners settings) {
        IronGolem boss = fight.boss();
        if (!settings.enabled || boss == null) return;
        if (TitanSpawners.place(fight.plugin(), settings, boss.getLocation()) > 0) {
            fight.announce(settings.message, TagResolver.empty());
        }
    }

    /** The opening roar: the boss stands still and can't be hurt while its core charges. */
    private static final class Roar implements TitanAbility {
        private final int windupTicks;

        Roar(int windupTicks) {
            this.windupTicks = Math.max(1, windupTicks);
        }

        @Override public @NotNull String id() { return "awakening-roar"; }
        @Override public boolean enabled() { return true; }
        @Override public int cooldownSeconds() { return 0; }
        @Override public @Nullable String message() { return null; }

        @Override
        public void start(@NotNull TitanEvent fight) {
            IronGolem boss = fight.boss();
            if (boss == null) return;
            fight.freeze(true);
            fight.setInvulnerable(true);
            boss.setGlowing(true);
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_ROAR, 3f, 0.5f);
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 2f, 0.6f);
        }

        @Override
        public boolean tick(@NotNull TitanEvent fight, int ticks) {
            IronGolem boss = fight.boss();
            if (boss == null) return true;

            Location base = boss.getLocation();
            double height = boss.getHeight();
            double progress = (double) ticks / windupTicks;
            for (int i = 0; i < 3; i++) {
                double angle = ticks * 0.4 + (Math.PI * 2 / 3) * i;
                double radius = boss.getWidth() * (1.4 - progress * 0.8);
                base.getWorld().spawnParticle(Particle.END_ROD,
                        base.clone().add(Math.cos(angle) * radius, height * progress, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
            }
            if (ticks % 5 == 0) base.getWorld().spawnParticle(Particle.LARGE_SMOKE, base, 10, 1.2, 0.2, 1.2, 0.02);
            if (ticks % 20 == 0) base.getWorld().playSound(base, Sound.BLOCK_BEACON_AMBIENT, 2f, 0.5f + (float) progress);

            if (ticks < windupTicks) return false;
            end(fight);
            base.getWorld().playSound(base, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.5f);
            base.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, base.clone().add(0, height / 2, 0), 1);
            return true;
        }

        @Override
        public void cancel(@NotNull TitanEvent fight) {
            end(fight);
        }

        private static void end(@NotNull TitanEvent fight) {
            fight.setInvulnerable(false);
            fight.freeze(false);
            IronGolem boss = fight.boss();
            if (boss != null && boss.isValid()) boss.setGlowing(false);
        }
    }

    /** A step that does one thing and finishes right away. */
    private record Instant(@NotNull String id, @NotNull java.util.function.Consumer<TitanEvent> action) implements TitanAbility {
        @Override public boolean enabled() { return true; }
        @Override public int cooldownSeconds() { return 0; }
        @Override public @Nullable String message() { return null; }
        @Override public void start(@NotNull TitanEvent fight) { action.accept(fight); }
        @Override public boolean tick(@NotNull TitanEvent fight, int ticks) { return true; }
    }
}
