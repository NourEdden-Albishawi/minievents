package net.playjfg.bosses.core;

import net.kyori.adventure.bossbar.BossBar;
import net.playjfg.bosses.core.model.BossModel;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One mob of a boss fight, with its own health and boss bar. Most bosses are a single body;
 * a boss with a mount is two, and is only beaten when both are down.
 */
final class BossBody {

    final @NotNull String name;
    final double maxHealth;
    final double scale;
    final double attackDamage;
    final @NotNull List<String> hitSounds;
    final @NotNull BossHud hud;

    volatile @Nullable Mob mob;
    /** Its 3D body for players with the resource pack, or null if it has none. */
    volatile @Nullable BossModel model;
    volatile double health;
    final double baseSpeed;
    /** Movement speed right now, including enrage. */
    volatile double speed;
    /** Out of health. */
    volatile boolean down;
    /** Down, and already taken out of the fight while the other body goes on. */
    volatile boolean buried;
    /** Its name tag shows old health. Updated at most once per tick, however many players hit it. */
    volatile boolean nameOutdated;

    BossBody(@NotNull Plugin plugin, @NotNull BossSettings config, @NotNull BossBar.Color color, @NotNull String name, double maxHealth,
             double scale, double attackDamage, double speed, @NotNull List<String> hitSounds) {
        this.name = name;
        this.maxHealth = Math.max(1, maxHealth);
        this.health = this.maxHealth;
        this.scale = scale;
        this.attackDamage = attackDamage;
        this.baseSpeed = speed;
        this.speed = speed;
        this.hitSounds = hitSounds;
        this.hud = new BossHud(plugin, config, color);
    }

    boolean is(@NotNull Entity entity) {
        Mob mine = mob;
        return mine != null && mine.getUniqueId().equals(entity.getUniqueId());
    }

    float progress() {
        return (float) Math.clamp(health / maxHealth, 0.0, 1.0);
    }

    int percent() {
        return (int) Math.ceil(Math.max(0, health) / maxHealth * 100);
    }
}
