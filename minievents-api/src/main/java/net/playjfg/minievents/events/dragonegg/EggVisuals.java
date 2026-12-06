package net.playjfg.minievents.events.dragonegg;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;

final class EggVisuals {
    private final DragonEggEvent event;
    private final Map<UUID,View> views=new ConcurrentHashMap<>();
    private final PurpleGlow glow;
    private record View(BossBar bar,boolean appliedGlow,int appliedHaste) {}

    EggVisuals(DragonEggEvent event) {
        this.event=event;
        glow=event.settings.yes("tracking.purple-glow") && Bukkit.getPluginManager().isPluginEnabled("packetevents")
            ? new PurpleGlow(event) : null;
    }
    void update(Player p,boolean holder,DragonEggEvent.View state) {
        var id=p.getUniqueId();
        var view=views.get(id);
        var display=state.bar();
        float progress=state.progress();
        EventState.Point target=state.target();
        if (view==null) {
            view=new View(BossBar.bossBar(display,progress,BossBar.Color.PURPLE,BossBar.Overlay.PROGRESS),false,0);
            if (state.showBar()) p.showBossBar(view.bar);
        } else {
            // Only update the boss bar if something changed.
            if (!view.bar.name().equals(display)) view.bar.name(display);
            if (view.bar.progress()!=progress) view.bar.progress(progress);
        }
        if (state.showBar()) p.showBossBar(view.bar); else p.hideBossBar(view.bar);
        boolean ownsGlow=effect(p,PotionEffectType.GLOWING,holder ? 1 : 0,view.appliedGlow ? 1 : 0)>0;
        int haste=effect(p,PotionEffectType.HASTE,event.haste(id),view.appliedHaste);
        views.put(id,new View(view.bar,ownsGlow,haste));
        health(p,holder);
        if (holder) {
            if (p.isGliding()) p.setGliding(false);
            if (p.hasPotionEffect(PotionEffectType.INVISIBILITY)) p.removePotionEffect(PotionEffectType.INVISIBILITY);
            ItemStack chest=p.getInventory().getChestplate();
            if (chest!=null && chest.getType()==Material.ELYTRA) {
                p.getInventory().setChestplate(null);
                p.getInventory().addItem(chest).values().forEach(left->p.getWorld().dropItemNaturally(p.getLocation(),left));
            }
            particles(p);
        }
        if (glow!=null) {
            try { glow.update(p,state.glow()); }
            catch (RuntimeException | LinkageError e) { event.getLogger().warning("Purple glow failed, turn off tracking.purple-glow: "+e); }
        }
        compass(p,target);
    }
    private void health(Player player,boolean holder) {
        AttributeInstance health=player.getAttribute(Attribute.MAX_HEALTH);
        if (health==null) return;
        AttributeModifier present=health.getModifier(event.healthKey);
        double bonus=event.settings.number("activity.health-bonus");
        if (holder && bonus>0 && present==null) {
            health.addTransientModifier(new AttributeModifier(event.healthKey,bonus,AttributeModifier.Operation.ADD_NUMBER));
        } else if (!holder && present!=null) {
            health.removeModifier(present);
            if (!player.isDead() && player.getHealth()>health.getValue()) player.setHealth(health.getValue());
        }
    }
    private int effect(Player p,PotionEffectType type,int desired,int applied) {
        var have=p.getPotionEffect(type);
        int duration=20*event.settings.integer("activity.effect-seconds",1,10);
        boolean ours=have!=null && applied>0 && have.getAmplifier()==applied-1 && have.getDuration()<=duration
            && have.isAmbient() && !have.hasParticles();
        if (desired==0) {
            if (ours) p.removePotionEffect(type);
            return 0;
        }
        if (have==null || ours || have.getAmplifier()<desired-1) {
            p.addPotionEffect(new PotionEffect(type,duration,desired-1,true,false,true));
            return desired;
        }
        return 0;
    }
    private void particles(Player p) {
        int count=event.settings.integer("tracking.particles",0,80);
        if (count==0) return;
        var loc=p.getLocation();
        loc.subtract(loc.getDirection().setY(0).multiply(.65)).add(0,.62,0);
        if (Particle.DRAGON_BREATH.getDataType()==Float.class) {
            p.getWorld().spawnParticle(Particle.DRAGON_BREATH,loc,count,.2,.3,.2,.01,1f);
        } else {
            p.getWorld().spawnParticle(Particle.DRAGON_BREATH,loc,count,.2,.3,.2,.01);
        }
    }
    private void compass(Player p,EventState.Point target) {
        var inv=p.getInventory();
        Location at=target!=null && p.getWorld().getName().equals(target.world()) ? target.location() : null;
        Location dest=at==null ? null : at.toBlockLocation();
        for (int slot=0;slot<inv.getSize();slot++) {
            ItemStack item=inv.getItem(slot);
            if (item==null || item.getType()!=Material.COMPASS
                || !item.getPersistentDataContainer().has(event.compassKey,PersistentDataType.BYTE)) continue;
            if (item.getItemMeta() instanceof CompassMeta compass && !Objects.equals(dest,compass.getLodestone())) {
                compass.setLodestoneTracked(false);
                compass.setLodestone(dest);
                item.setItemMeta(compass);
                inv.setItem(slot,item);
            }
        }
    }
    void capture(EventState.Point point) {
        Location location=point.location();
        if (location!=null) Bukkit.getRegionScheduler().execute(event.host,location,()->location.getWorld().strikeLightningEffect(location));
        Bukkit.getGlobalRegionScheduler().execute(event.host,()->Bukkit.getOnlinePlayers().forEach(p->
            p.getScheduler().run(event.host,t -> {
                String sound=event.settings.text("tracking.sound");
                String key=sound.contains(":") ? sound : "minecraft:"+sound.toLowerCase(Locale.ROOT).replace('_','.');
                p.playSound(p.getLocation(),key,SoundCategory.MASTER,(float)event.settings.number("tracking.sound-volume"),
                    (float)event.settings.number("tracking.sound-pitch"));
            },null)));
    }
    void forget(Player p) {
        View old=views.remove(p.getUniqueId());
        if (old!=null) {
            health(p,false);
            effect(p,PotionEffectType.HASTE,0,old.appliedHaste);
            effect(p,PotionEffectType.GLOWING,0,old.appliedGlow?1:0);
            p.hideBossBar(old.bar);
        }
        if (glow!=null) glow.forget(p.getUniqueId());
    }
    void clearCarrier(Player p) {
        health(p,false);
        View old=views.get(p.getUniqueId());
        if (old!=null && old.appliedGlow) {
            effect(p,PotionEffectType.GLOWING,0,1);
            views.put(p.getUniqueId(),new View(old.bar,false,old.appliedHaste));
        }
    }
    void shutdown() {
        if (glow!=null) glow.shutdown();
        // Event turned off: remove the boss bar, extra hearts, glow and haste from everyone.
        for (var id:List.copyOf(views.keySet())) {
            Player p=Bukkit.getPlayer(id);
            if (p==null) continue;
            if (event.host.isEnabled()) p.getScheduler().run(event.host,t -> forget(p),null);
            else forget(p);
        }
        if (!event.host.isEnabled()) views.clear();
    }
}
