package net.playjfg.bosses.item;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/** Hunter's Charm: less damage from the minions of every boss while it's in the offhand. Nothing else, so PvP isn't touched. */
public final class HuntersCharmListener implements Listener {

    private final Supplier<BossesConfig> config;

    public HuntersCharmListener(@NotNull Supplier<BossesConfig> config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMinionHit(@NotNull EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isMinion(event.getDamager())) return;
        if (!BossItems.is(player.getInventory().getItemInOffHand(), BossItemType.HUNTERS_CHARM)) return;
        double percent = Math.clamp(config.get().beastmaster.items.charm.damageReductionPercent, 0, 100);
        event.setDamage(event.getDamage() * (1 - percent / 100));
    }

    private static boolean isMinion(@NotNull Entity damager) {
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) damager = shooter;
        return damager.getPersistentDataContainer().has(BossFight.MINION_TAG);
    }
}
