package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/** Routes damage to the running Titan, keeps it from dropping loot, and stops the Anchor being placed. */
public final class TitanListener implements Listener {

    private final TitanModule module;
    private final Supplier<BossesConfig> config;

    public TitanListener(@NotNull TitanModule module, @NotNull Supplier<BossesConfig> config) {
        this.module = module;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        TitanEvent titan = module.bossEvent(event.getEntity());
        if (titan != null) titan.handleDamage(event);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        var tags = event.getEntity().getPersistentDataContainer();
        if (!tags.has(TitanEvent.BOSS_TAG) && !tags.has(TitanEvent.SPAWNED_TAG)) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!TitanAnchorItem.is(event.getItemInHand())) return;
        event.setCancelled(true);
        MessageService.send(event.getPlayer(), config.get().titan.messages.cannotPlace);
    }
}
