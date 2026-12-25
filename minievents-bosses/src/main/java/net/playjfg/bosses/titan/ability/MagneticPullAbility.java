package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The boss magnetizes and drags nearby players toward it (harder for iron and netherite armor),
 * then slams everyone close by.
 */
public final class MagneticPullAbility implements BossAbility {

    private final BossesConfig.MagneticPull settings;

    private final double radius;
    /** How hard each player is pulled. Their armor is only looked at once per cast. */
    private final Map<UUID, Double> strengths = new HashMap<>();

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
        strengths.clear();
        fight.freeze(true);
        fight.animate("pull", Math.max(1, settings.windupTicks));
        // They hang in the air until he slams.
        fight.ground().rocks(boss.getLocation(), 3, Math.min(9, radius), 9, 2.6, settings.windupTicks + settings.pullTicks - 12);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;

        int windup = Math.max(1, settings.windupTicks);
        int pullEnd = windup + Math.max(1, settings.pullTicks);
        if (ticks <= pullEnd) {
            boolean pulling = ticks > windup;
            Location at = boss.getLocation();
            if (ticks % 8 == 1) fight.fx().ring(at, Math.min(10, radius), 1, 9, 0.22f, TitaniumFx.ENERGY);
            if (pulling) {
                for (Player player : fight.fighters(radius)) pull(player, at);
            }
            // Everything made of iron flies to him, from where they stand.
            if (ticks % (pulling ? 2 : 4) == 0) {
                Location core = at.clone().add(0, boss.getHeight() * 0.5, 0);
                Look iron = Look.item(new ItemStack(ticks % 3 == 0 ? Material.IRON_INGOT : Material.IRON_NUGGET));
                for (Player player : fight.targets(radius)) fight.fx().fly(player.getLocation().add(0, 1, 0), core, 7, 0.4f, iron);
            }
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

        double strength = strengths.computeIfAbsent(player.getUniqueId(),
                id -> settings.strength * (1 + heavyArmorPieces(player) * settings.armorBonusPercent / 100.0));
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
        fight.sound("magnetic-pull-hit", at);
        fight.fx().flash(at.clone().add(0, 0.5, 0), 2, TitaniumFx.LIGHT, TitaniumFx.ENERGY);
        fight.fx().burst(at.clone().add(0, 0.4, 0), 14, 3.5, 2.5, Look.ground(at), TitaniumFx.IRON);
        fight.ground().wave(at, 1.5, settings.slamRadius + 1.5, 0.9, 0.9, 40);
        fight.ground().cracks(at, 6, settings.slamRadius, 30, TitaniumFx.CRACK, TitaniumFx.ENERGY);

        for (Player player : fight.fighters(settings.slamRadius)) {
            fight.hurt(player, settings.slamDamage);
            Vector away = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) away.normalize().multiply(0.6);
            player.setVelocity(away.setY(0.5));
        }
    }
}
