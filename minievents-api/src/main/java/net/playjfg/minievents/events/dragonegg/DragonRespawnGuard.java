package net.playjfg.minievents.events.dragonegg;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.boss.DragonBattle;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

final class DragonRespawnGuard implements Listener {
    private final DragonEggEvent plugin;

    DragonRespawnGuard(DragonEggEvent plugin) {
        this.plugin=plugin;
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction()!=Action.RIGHT_CLICK_BLOCK || event.getItem()==null ||
                event.getItem().getType()!=Material.END_CRYSTAL || event.getClickedBlock()==null) return;
        var base=event.getClickedBlock();
        DragonBattle battle=completedBattle(base.getWorld());
        if (battle!=null && atRitualPoint(base.getLocation().add(.5,1,.5),battle.getEndPortalLocation())) {
            event.setCancelled(true);
            plugin.tell(event.getPlayer(),"dragon-respawn-blocked");
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void ritualCrystal(EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof EnderCrystal crystal)) return;
        DragonBattle battle=completedBattle(crystal.getWorld());
        if (battle==null || !atRitualPoint(crystal.getLocation(),battle.getEndPortalLocation())) return;

        event.setCancelled(true);
        if (event.getPlayer()!=null) plugin.tell(event.getPlayer(),"dragon-respawn-blocked");
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void dragonSpawn(CreatureSpawnEvent event) {
        if (event.getEntity() instanceof EnderDragon dragon && completedBattle(dragon.getWorld())!=null) {
            event.setCancelled(true);
        }
    }

    private DragonBattle completedBattle(World world) {
        if (!plugin.settings.yes("restrictions.prevent-dragon-respawn") || world.getEnvironment()!=World.Environment.THE_END) return null;
        DragonBattle battle=world.getEnderDragonBattle();
        return battle!=null && battle.hasBeenPreviouslyKilled() ? battle : null;
    }

    private static boolean atRitualPoint(Location crystal,Location portal) {
        if (portal==null || crystal.getBlockY()!=portal.getBlockY()+1) return false;
        int x=Math.abs(crystal.getBlockX()-portal.getBlockX());
        int z=Math.abs(crystal.getBlockZ()-portal.getBlockZ());
        return (x==3 && z==0) || (x==0 && z==3);
    }
}
