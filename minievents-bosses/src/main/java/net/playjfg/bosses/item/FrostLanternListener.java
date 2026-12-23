package net.playjfg.bosses.item;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Keeps powder snow from freezing players who hold a Frost Lantern in their offhand. There is no event for
 * the cold building up, so each player has a small check running on their own thread.
 * The Frostbite part is in the Warden's own Frostbite class.
 */
public final class FrostLanternListener implements Listener {

    private static final long CHECK_TICKS = 5;

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final Map<UUID, ScheduledTask> checks = new ConcurrentHashMap<>();

    public FrostLanternListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
        for (Player player : Bukkit.getOnlinePlayers()) watch(player); // after a plugin reload
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        watch(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(@NotNull PlayerPostRespawnEvent event) {
        watch(event.getPlayer()); // dying can end the old check
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        ScheduledTask check = checks.remove(event.getPlayer().getUniqueId());
        if (check != null) check.cancel();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFreezeDamage(@NotNull EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FREEZE && event.getEntity() instanceof Player player && isProtected(player)) {
            event.setCancelled(true);
        }
    }

    private void watch(@NotNull Player player) {
        ScheduledTask check = player.getScheduler().runAtFixedRate(plugin, t -> {
            if (player.isInPowderedSnow() && player.getFreezeTicks() > 0 && isProtected(player)) player.setFreezeTicks(0);
        }, null, CHECK_TICKS, CHECK_TICKS);
        ScheduledTask old = check == null ? checks.remove(player.getUniqueId()) : checks.put(player.getUniqueId(), check);
        if (old != null) old.cancel();
    }

    private boolean isProtected(@NotNull Player player) {
        return config.get().frostWarden.items.lantern.powderSnowImmunity
                && BossItems.is(player.getInventory().getItemInOffHand(), BossItemType.FROST_LANTERN);
    }
}
