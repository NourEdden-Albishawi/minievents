package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Fx;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The boss magnetizes and drags nearby players toward it (harder for iron and netherite armor),
 * then slams everyone close by.
 */
public final class MagneticPullAbility implements BossAbility {

    private final BossesConfig.MagneticPull settings;

    private final double radius;

    public MagneticPullAbility(@NotNull BossesConfig.MagneticPull settings) {
        this(settings, settings.radius);
    }

    /** Same pull with a different reach, for other attacks to reuse. */
    public MagneticPullAbility(@NotNull BossesConfig.MagneticPull settings, double radius) {
        this.settings = settings;
        this.radius = radius;
    }

    @Override public @NotNull String id() { return "magnetic-pull"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(radius).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        fight.freeze(true);
        fight.animate("pull", Math.max(1, settings.windupTicks));
        boss.getWorld().playSound(boss.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 2f, 0.5f);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;

        int windup = Math.max(1, settings.windupTicks);
        int pullEnd = windup + Math.max(1, settings.pullTicks);
        Location core = boss.getLocation().add(0, boss.getHeight() * 0.5, 0);

        if (ticks <= pullEnd) {
            boolean pulling = ticks > windup;
            for (Player player : fight.fighters(radius)) {
                if (ticks % 2 == 0) Fx.line(player.getLocation().add(0, 1, 0), core, 0.6, Fx.MAGNET);
                if (pulling) pull(player, boss.getLocation());
            }
            if (pulling && ticks % 4 == 0) boss.getWorld().playSound(core, Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.6f);
            return false;
        }

        fight.stopAnimation("pull");
        fight.animate("pound", 0);
        slam(fight, boss);
        fight.freeze(false);
        return true;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.stopAnimation("pull");
        fight.freeze(false);
    }

    private void pull(@NotNull Player player, @NotNull Location target) {
        Vector toward = target.toVector().subtract(player.getLocation().toVector());
        double distance = toward.length();
        if (distance < 2.5) return;

        double strength = settings.strength * (1 + heavyArmorPieces(player) * settings.armorBonusPercent / 100.0);
        Vector velocity = toward.setY(0).normalize().multiply(strength);
        velocity.setY(Math.max(player.getVelocity().getY(), 0.08)); // a little lift so they don't snag on blocks
        player.setVelocity(velocity);
    }

    private static int heavyArmorPieces(@NotNull Player player) {
        int count = 0;
        for (ItemStack piece : player.getInventory().getArmorContents()) {
            if (piece == null) continue;
            Material type = piece.getType();
            String name = type.name();
            if (name.startsWith("IRON_") || name.startsWith("NETHERITE_")) count++;
        }
        return count;
    }

    private void slam(@NotNull BossFight fight, @NotNull Mob boss) {
        Location at = boss.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 2f, 0.5f);
        at.getWorld().playSound(at, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.7f);
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 2, 0.8, 0.2, 0.8, 0);
        at.getWorld().spawnParticle(Particle.BLOCK, at, 40, 2, 0.2, 2, at.clone().subtract(0, 1, 0).getBlock().getBlockData());
        DisplayFx.debris(fight, at, Material.IRON_BLOCK.createBlockData(), 10, 2.5);

        for (Player player : fight.fighters(settings.slamRadius)) {
            fight.hurt(player, settings.slamDamage);
            Vector away = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) away.normalize().multiply(0.6);
            player.setVelocity(away.setY(0.5));
        }
    }
}
