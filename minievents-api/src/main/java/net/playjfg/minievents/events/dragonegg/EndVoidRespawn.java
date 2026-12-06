package net.playjfg.minievents.events.dragonegg;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.persistence.PersistentDataType;

final class EndVoidRespawn implements Listener {
    private final DragonEggEvent plugin;
    private final NamespacedKey pending;
    private final Set<UUID> teleporting=ConcurrentHashMap.newKeySet();

    EndVoidRespawn(DragonEggEvent plugin) {
        this.plugin=plugin;
        pending=new NamespacedKey(DragonEggEvent.NS,"end_void_respawn");
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void death(PlayerDeathEvent e) {
        Player p=e.getEntity();
        if (p.getWorld().getEnvironment()==World.Environment.THE_END &&
                e.getDamageSource().getDamageType().getKey().getKey().equals("out_of_world"))
            p.getPersistentDataContainer().set(pending,PersistentDataType.BYTE,(byte)1);
        else p.getPersistentDataContainer().remove(pending);
    }

    void afterRespawn(Player p) {
        var data=p.getPersistentDataContainer();
        if (!data.has(pending,PersistentDataType.BYTE) || p.isDead() || !p.isValid()) return;
        // If the player's bed/anchor is broken, the server forgets their spawn point.
        if (p.getRespawnLocation(false)!=null || !Bukkit.getPluginManager().isPluginEnabled("JFGCore")) {
            data.remove(pending);
            return;
        }
        Location spawn=Integrations.serverSpawn();
        if (spawn==null) return;
        UUID id=p.getUniqueId();
        if (!teleporting.add(id)) return;
        try {
            p.teleportAsync(spawn).whenComplete((ok,error)->{
                var task=p.getScheduler().run(plugin.host,t->{
                    teleporting.remove(id);
                    if (Boolean.TRUE.equals(ok)) data.remove(pending);
                },()->teleporting.remove(id));
                if (task==null) teleporting.remove(id);
            });
        } catch (RuntimeException error) {
            teleporting.remove(id);
            throw error;
        }
    }
}
