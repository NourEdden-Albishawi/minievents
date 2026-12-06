package net.playjfg.minievents.events.dragonegg;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffectType;

final class EggProtection implements Listener {
    private final DragonEggEvent event;
    EggProtection(DragonEggEvent event) { this.event=event; }
    private boolean egg(ItemStack item) { return event.tagged(item); }
    // Check the block type first: this runs very often, so keep it fast.
    private boolean egg(Block block) { return block.getType()==Material.DRAGON_EGG && event.recordedBlock(block); }
    @EventHandler public void join(PlayerJoinEvent e) { event.joined(e.getPlayer()); }
    @EventHandler(priority=EventPriority.LOWEST) public void quit(PlayerQuitEvent e) { event.quit(e.getPlayer()); }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void death(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::egg);
        e.getItemsToKeep().removeIf(this::egg);
        Player p=e.getEntity();
        event.death(p,p.getKiller(),e.getDamageSource().getDamageType().getKey().getKey().equals("out_of_world"));
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void drop(PlayerDropItemEvent e) {
        if (!egg(e.getItemDrop().getItemStack())) return;
        e.setCancelled(true);
        event.dropped(e.getPlayer(),e.getItemDrop());
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void pickup(EntityPickupItemEvent e) {
        if (egg(e.getItem().getItemStack())) {
            boolean blocked=e.isCancelled();
            e.setCancelled(true);
            if (!blocked && e.getEntity() instanceof Player p) event.pick(p,e.getItem());
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void hopperPickup(InventoryPickupItemEvent e) { if (egg(e.getItem().getItemStack())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void hopperMove(InventoryMoveItemEvent e) { if (egg(e.getItem())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void merge(ItemMergeEvent e) {
        if (egg(e.getEntity().getItemStack()) || egg(e.getTarget().getItemStack())) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void despawn(ItemDespawnEvent e) { if (egg(e.getEntity().getItemStack())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.MONITOR)
    public void entitiesLoaded(EntitiesLoadEvent e) {
        for (var entity:e.getEntities()) if (entity instanceof Item item && egg(item.getItemStack())) {
            if (!event.validGround(item)) item.remove();
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Item item && egg(item.getItemStack())) {
            e.setCancelled(true);
            if (e.getCause()==EntityDamageEvent.DamageCause.VOID) event.voided(item);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void removeFromVoid(EntityRemoveEvent e) {
        if (e.getCause()==EntityRemoveEvent.Cause.OUT_OF_WORLD && e.getEntity() instanceof Item item
                && egg(item.getItemStack())) event.voided(item);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        boolean tagged=egg(e.getCurrentItem()) || egg(e.getCursor());
        if (e.getWhoClicked() instanceof Player player) {
            if (e.getHotbarButton()>=0) tagged|=egg(player.getInventory().getItem(e.getHotbarButton()));
            if (e.getClick()==ClickType.SWAP_OFFHAND) tagged|=egg(player.getInventory().getItemInOffHand());
            if (tagged) { e.setCancelled(true); event.tell(player,"no-storage"); }
        } else if (tagged) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if (egg(e.getOldCursor()) || e.getNewItems().values().stream().anyMatch(this::egg)) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void entityInteract(PlayerInteractEntityEvent e) {
        var item=e.getPlayer().getInventory().getItem(e.getHand());
        if (egg(item)) { e.setCancelled(true); event.tell(e.getPlayer(),"no-storage"); }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        if (e.getClickedBlock()!=null && egg(e.getClickedBlock())) {
            boolean blocked=e.isCancelled();
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
            // Anyone can take a placed egg, even in a claim, so it can never be hidden.
            // No fake break event, so other plugins (logs, jobs) aren't confused.
            if (e.getAction()==Action.LEFT_CLICK_BLOCK && event.currentPlaced(e.getClickedBlock())) {
                event.breakPlaced(e.getPlayer(),e.getClickedBlock());
            }
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void checkPlacement(BlockPlaceEvent e) {
        if (egg(e.getItemInHand()) && !event.canPlace(e.getPlayer(),e.getItemInHand())) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void placed(BlockPlaceEvent e) {
        if (egg(e.getItemInHand()) && e.canBuild()) event.placed(e.getPlayer(),e.getBlockPlaced(),e.getItemInHand());
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void broken(BlockBreakEvent e) {
        if (!egg(e.getBlock())) return;
        e.setCancelled(true);
        event.breakPlaced(e.getPlayer(),e.getBlock());
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void physics(BlockPhysicsEvent e) { if (egg(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void extend(BlockPistonExtendEvent e) { if (e.getBlocks().stream().anyMatch(this::egg)) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void retract(BlockPistonRetractEvent e) { if (e.getBlocks().stream().anyMatch(this::egg)) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void entityExplosion(EntityExplodeEvent e) { e.blockList().removeIf(this::egg); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void blockExplosion(BlockExplodeEvent e) { e.blockList().removeIf(this::egg); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void changeBlock(EntityChangeBlockEvent e) { if (egg(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void commands(PlayerCommandPreprocessEvent e) {
        if (!event.restricted(e.getPlayer())) return;
        String input=e.getMessage().substring(1).trim();
        String[] parts=input.split("\\s+",2);
        var command=Bukkit.getCommandMap().getCommand(parts[0].toLowerCase(java.util.Locale.ROOT));
        String canonical=command==null ? input : command.getName()+(parts.length==2 ? " "+parts[1] : "");
        if (event.settings.blocked(input) || event.settings.blocked(canonical)) {
            e.setCancelled(true); event.tell(e.getPlayer(),"banned-command");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void glide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && event.restricted(p)) {
            e.setCancelled(true); event.tell(p,"no-elytra");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void boost(PlayerElytraBoostEvent e) {
        if (event.restricted(e.getPlayer())) { e.setCancelled(true); event.tell(e.getPlayer(),"no-elytra"); }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void potion(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p && event.restricted(p) && e.getNewEffect()!=null
            && e.getNewEffect().getType().equals(PotionEffectType.INVISIBILITY)) {
            e.setCancelled(true);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void consume(PlayerItemConsumeEvent e) {
        if (event.restricted(e.getPlayer()) && e.getItem().getItemMeta() instanceof PotionMeta meta
            && (meta.getCustomEffects().stream().anyMatch(effect -> effect.getType().equals(PotionEffectType.INVISIBILITY))
                || Objects.toString(meta.getBasePotionType(),"").contains("INVISIBILITY"))) {
            e.setCancelled(true); event.tell(e.getPlayer(),"no-invisibility");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void move(PlayerMoveEvent e) {
        if (e.hasChangedBlock()) safeBoundary(e);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e) { safeBoundary(e); }
    private void safeBoundary(PlayerMoveEvent e) {
        if (event.blockZone() && event.restricted(e.getPlayer()) && e.getTo()!=null
            && event.settings.safe(EventState.Point.of(e.getTo()))
            && !event.settings.safe(EventState.Point.of(e.getFrom()))) {
            e.setCancelled(true);
            var p=e.getPlayer();
            var backwards=p.getLocation().getDirection().setY(0).multiply(-event.settings.number("restrictions.safe-zone.knockback"));
            p.getScheduler().run(event.host,t -> p.setVelocity(backwards.setY(.18)),null);
            event.tell(p,"safe-zone");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void forcePvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player carrier) || !event.restricted(carrier)
            || !(e.getDamageSource().getCausingEntity() instanceof Player attacker)
            || attacker.getUniqueId().equals(carrier.getUniqueId())) return;
        // force-pvp-holder: the egg holder can be hit anywhere, even in no-PvP claims.
        // FORCE_PVP: also inside safe zones.
        boolean inSafe=event.settings.safe(EventState.Point.of(carrier.getLocation()));
        boolean force=inSafe ? !event.blockZone() : event.settings.yes("restrictions.force-pvp-holder");
        if (!force) return;
        var owner=event.integrations.cached(carrier.getUniqueId());
        var opponent=event.integrations.cached(attacker.getUniqueId());
        boolean sameTeam=owner!=null && opponent!=null && owner.id().equals(opponent.id());
        if (!sameTeam && carrier.getWorld().getPVP()) {
            e.setCancelled(false);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void xp(PlayerExpChangeEvent e) {
        if (e.getAmount()>0 && event.settings.button("activity.team-boost","XP") && event.teamBoost(e.getPlayer().getUniqueId())) {
            e.setAmount((int)Math.min(Integer.MAX_VALUE,Math.round(e.getAmount()*event.settings.number("activity.xp-multiplier"))));
        }
    }
}
