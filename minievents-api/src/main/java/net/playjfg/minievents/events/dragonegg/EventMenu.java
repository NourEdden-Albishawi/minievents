package net.playjfg.minievents.events.dragonegg;

import java.time.LocalTime;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * The /degg menu. Admins see the setup (locations, start/stop, settings).
 * Players see the status, the tracker compass and their reward.
 */
final class EventMenu implements Listener {

    private enum Screen { PLAYER, ADMIN, SETTINGS }

    private static final class Holder implements InventoryHolder {
        final Screen screen;
        final Map<Integer,Runnable> left=new HashMap<>(), right=new HashMap<>();
        final Map<Integer,Runnable> shiftLeft=new HashMap<>(), shiftRight=new HashMap<>();
        Inventory inventory;
        Holder(Screen screen) { this.screen=screen; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private enum Kind { BOOL, INT, NUMBER, CHOICE, TIME }
    private record Option(String path,String label,Material icon,Kind kind,double step,double min,double max,
                          List<String> choices,String note) {}

    private static final List<Option> OPTIONS=List.of(
        new Option("event.days","Event length (days)",Material.CLOCK,Kind.INT,1,1,365,null,null),
        new Option("event.active-from","Daily start time",Material.SUNFLOWER,Kind.TIME,30,0,0,null,null),
        new Option("event.active-until","Daily end time",Material.BLACK_DYE,Kind.TIME,30,0,0,null,null),
        new Option("event.offline-minutes","Team offline → egg exposed (min)",Material.SKELETON_SKULL,Kind.INT,1,0,1440,null,null),
        new Option("event.require-team","Need a team to hold the egg",Material.WHITE_BANNER,Kind.BOOL,0,0,0,null,null),
        new Option("event.trophy-days","Winner trophy days",Material.DRAGON_HEAD,Kind.INT,1,0,365,null,null),
        new Option("activity.reward-seconds","Reward every (seconds)",Material.REPEATER,Kind.INT,60,10,86400,null,null),
        new Option("activity.reward-amount","Reward per member",Material.EMERALD,Kind.NUMBER,5,0,1_000_000,null,null),
        new Option("activity.reward-currency","Reward currency",Material.GOLD_INGOT,Kind.CHOICE,0,0,0,List.of("SHARDS","MONEY"),null),
        new Option("activity.holder-shards","Extra shards for holder",Material.AMETHYST_SHARD,Kind.NUMBER,1,0,1_000_000,null,null),
        new Option("activity.team-boost","Team boost",Material.EXPERIENCE_BOTTLE,Kind.CHOICE,0,0,0,List.of("NONE","SELL","XP","HASTE"),
            "SELL needs JFGWorth + Vault"),
        new Option("activity.sale-percent","Sell boost %",Material.GOLD_NUGGET,Kind.NUMBER,5,0,1000,null,null),
        new Option("activity.health-bonus","Holder extra health",Material.GOLDEN_APPLE,Kind.NUMBER,1,0,40,null,null),
        new Option("restrictions.safe-zone.mode","Safe zone mode",Material.SHIELD,Kind.CHOICE,0,0,0,List.of("BLOCK_ENTRY","FORCE_PVP"),null),
        new Option("restrictions.force-pvp-holder","Holder hittable everywhere",Material.IRON_SWORD,Kind.BOOL,0,0,0,null,
            "Stops hiding in no-PvP claims"),
        new Option("restrictions.allow-place","Allow placing the egg",Material.DRAGON_EGG,Kind.BOOL,0,0,0,null,null),
        new Option("restrictions.placed-minutes","Placed egg drops after (min)",Material.HOPPER,Kind.INT,1,1,1440,null,null),
        new Option("restrictions.prevent-dragon-respawn","Block dragon respawn",Material.END_CRYSTAL,Kind.BOOL,0,0,0,null,null),
        new Option("tracking.reveal-seconds","Reveal location every (s)",Material.SPYGLASS,Kind.INT,30,10,86400,null,null),
        new Option("tracking.approximate-grid","Reveal accuracy (blocks)",Material.MAP,Kind.INT,10,1,10000,null,null),
        new Option("tracking.compass-price","Tracker compass price",Material.COMPASS,Kind.NUMBER,10,0,1_000_000,null,null),
        new Option("tracking.compass-currency","Compass currency",Material.GOLD_BLOCK,Kind.CHOICE,0,0,0,List.of("SHARDS","MONEY"),null),
        new Option("tracking.bossbar-when-idle","Boss bar when no event",Material.PURPLE_BANNER,Kind.BOOL,0,0,0,null,null),
        new Option("tracking.purple-glow","Purple name glow",Material.GLOWSTONE_DUST,Kind.BOOL,0,0,0,null,
            "Needs a restart. Turn off if players get kicked"),
        new Option("prizes.total","Winner prize (total)",Material.NETHER_STAR,Kind.NUMBER,500,0,100_000_000,null,null),
        new Option("prizes.currency","Prize currency",Material.DIAMOND,Kind.CHOICE,0,0,0,List.of("SHARDS","MONEY"),null),
        new Option("prizes.trophy-haste-level","Winner haste level",Material.GOLDEN_PICKAXE,Kind.INT,1,0,5,null,null));

    private final DragonEggEvent plugin;
    private final Set<UUID> confirmReset=new HashSet<>(), confirmFinish=new HashSet<>();

    EventMenu(DragonEggEvent plugin) { this.plugin=plugin; }

    void open(Player p) {
        if (p.hasPermission("dragonegg.admin")) admin(p); else player(p);
    }

    // ---------------------------------------------------------------- player
    private void player(Player p) {
        Holder h=new Holder(Screen.PLAYER);
        Inventory inv=Bukkit.createInventory(h,27,plugin.settings.component("egg-name",Map.of()));
        h.inventory=inv;
        fill(inv);
        inv.setItem(11,item(Material.DRAGON_EGG,"Status",NamedTextColor.LIGHT_PURPLE,List.of(plain(plugin.view().bar()))));
        set(h,13,item(Material.COMPASS,"Buy tracker compass",NamedTextColor.AQUA,List.of(
            gray("Price: "+fmt(plugin.settings.number("tracking.compass-price"))+" "+plugin.settings.text("tracking.compass-currency")),
            gray("Points to the egg"))),() -> { p.closeInventory(); plugin.menuBuy(p); });
        set(h,15,item(Material.DRAGON_HEAD,"Claim keepsake",NamedTextColor.GREEN,List.of(gray("If your team won"))),
            () -> { p.closeInventory(); plugin.menuClaim(p); });
        p.openInventory(inv);
    }

    // ---------------------------------------------------------------- admin
    private void admin(Player p) {
        Holder h=new Holder(Screen.ADMIN);
        Inventory inv=Bukkit.createInventory(h,54,Component.text("Dragon Egg · Setup",NamedTextColor.DARK_PURPLE));
        h.inventory=inv;
        fill(inv);
        var s=plugin.settings;
        boolean initialOk=s.initial.location()!=null, exposedOk=s.exposed.location()!=null;
        var phase=plugin.phase();

        inv.setItem(4,item(Material.DRAGON_EGG,"Event status",NamedTextColor.LIGHT_PURPLE,List.of(
            gray(plugin.menuStatus()),plain(plugin.view().bar()))));

        // Steps 1 and 2: set the locations
        inv.setItem(10,item(Material.PAPER,"Setup: 3 steps",NamedTextColor.YELLOW,List.of(
            gray("1. Stand where the egg starts → click the egg spawn"),
            gray("2. Stand at the fallback spot → click the fallback"),
            gray("3. Click START. Done!"))));
        set(h,12,item(initialOk ? Material.LIME_CONCRETE : Material.RED_CONCRETE,"1. Egg spawn = here",NamedTextColor.GREEN,List.of(
            gray("Now: "+where(s.initial)+(initialOk ? "" : "  (world missing!)")),
            gray("Stand on solid ground, click to set"))),() -> location(p,"locations.initial"));
        set(h,13,item(exposedOk ? Material.LIME_CONCRETE : Material.RED_CONCRETE,"2. Fallback spot = here",NamedTextColor.GREEN,List.of(
            gray("Now: "+where(s.exposed)+(exposedOk ? "" : "  (world missing!)")),
            gray("Used when the team goes offline / egg hits the void"))),() -> location(p,"locations.exposed"));
        set(h,14,item(Material.COMPARATOR,"Check setup",NamedTextColor.AQUA,List.of(gray("Teams, currency, locations, saving"))),
            () -> { p.closeInventory(); plugin.menuCheck(p); });
        set(h,16,item(Material.WRITABLE_BOOK,"All settings",NamedTextColor.GOLD,List.of(gray("Rewards, times, rules, prizes"))),
            () -> settings(p));

        // Start / stop buttons
        if (phase==EventState.Phase.IDLE) {
            set(h,29,item(Material.EMERALD_BLOCK,"3. START event",NamedTextColor.GREEN,List.of(
                gray("Runs "+s.integer("event.days",1,365)+" days, daily "+s.from+" → "+s.until+" ("+s.zone.getId()+")"))),
                () -> act(p,"start",""));
        } else if (phase==EventState.Phase.RUNNING) {
            set(h,29,item(Material.ORANGE_CONCRETE,"Pause",NamedTextColor.GOLD,List.of(gray("Time left is kept"))),() -> act(p,"pause",""));
        } else if (phase==EventState.Phase.PAUSED) {
            set(h,29,item(Material.LIME_CONCRETE,"Resume",NamedTextColor.GREEN,List.of()),() -> act(p,"resume",""));
        }
        String ov=plugin.override();
        set(h,30,item(ov.equals("on") ? Material.LIME_DYE : ov.equals("off") ? Material.GRAY_DYE : Material.CLOCK,
            "Egg active: "+ov.toUpperCase(Locale.ROOT),NamedTextColor.AQUA,List.of(
                gray("AUTO = daily schedule, ON = always, OFF = hidden"),gray("Click to switch (great for streams: ON)"))),
            () -> act(p,"activity",switch (ov) { case "auto" -> "on"; case "on" -> "off"; default -> "auto"; }));
        set(h,31,item(Material.ENDER_PEARL,"Recall egg to me",NamedTextColor.LIGHT_PURPLE,List.of(gray("Drops the egg where you stand"))),
            () -> act(p,"recall",""));
        boolean finishArmed=confirmFinish.contains(p.getUniqueId());
        set(h,32,item(Material.NETHER_STAR,finishArmed ? "Click again to FINISH" : "Finish event now",NamedTextColor.GOLD,List.of(
            gray("Ends it and pays the team holding the egg"))),() -> {
                if (confirmFinish.remove(p.getUniqueId())) act(p,"finish","");
                else { confirmFinish.add(p.getUniqueId()); admin(p); }
            });
        boolean resetArmed=confirmReset.contains(p.getUniqueId());
        set(h,33,item(Material.TNT,resetArmed ? "Click again to RESET" : "Reset event",NamedTextColor.RED,List.of(
            gray("Clears the running event"),gray("Pending prizes and keepsakes stay"))),() -> {
                if (confirmReset.remove(p.getUniqueId())) act(p,"reset","confirm");
                else { confirmReset.add(p.getUniqueId()); admin(p); }
            });
        set(h,49,item(Material.BARRIER,"Close",NamedTextColor.RED,List.of()),p::closeInventory);
        p.openInventory(inv);
    }

    private void act(Player p,String action,String value) {
        plugin.menuAction(p,action,value);
        // Re-open the menu after the action is done.
        p.getScheduler().runDelayed(plugin.host,t -> { if (p.isOnline()) admin(p); },null,5L);
    }

    private void location(Player p,String path) {
        var loc=p.getLocation();
        if (plugin.settings.safe(EventState.Point.of(loc))) {
            p.sendMessage(Component.text("That spot is inside a safe zone, pick another.",NamedTextColor.RED));
            return;
        }
        if (!loc.clone().subtract(0,1,0).getBlock().getType().isSolid()) {
            p.sendMessage(Component.text("Stand on a solid block first.",NamedTextColor.RED));
            return;
        }
        boolean ok=plugin.setLocation(path,loc);
        p.sendMessage(Component.text(ok ? "Saved." : "Couldn't save that location (see console).",ok ? NamedTextColor.GREEN : NamedTextColor.RED));
        admin(p);
    }

    // ---------------------------------------------------------------- settings
    private void settings(Player p) {
        Holder h=new Holder(Screen.SETTINGS);
        Inventory inv=Bukkit.createInventory(h,54,Component.text("Dragon Egg · Settings",NamedTextColor.DARK_PURPLE));
        h.inventory=inv;
        fill(inv);
        var cfg=plugin.getConfig();
        for (int i=0;i<OPTIONS.size() && i<45;i++) {
            Option o=OPTIONS.get(i);
            List<Component> lore=new ArrayList<>();
            lore.add(Component.text("Now: ",NamedTextColor.GRAY).append(Component.text(show(o),NamedTextColor.AQUA))
                .decoration(TextDecoration.ITALIC,false));
            switch (o.kind) {
                case BOOL, CHOICE -> lore.add(gray("Click to change"));
                case TIME -> lore.add(gray("Left +30 min · Right -30 min · Shift = 1 hour"));
                default -> lore.add(gray("Left +"+fmt(o.step)+" · Right -"+fmt(o.step)+" · Shift ×10"));
            }
            if (o.note!=null) lore.add(Component.text(o.note,NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC,false));
            int slot=i;
            h.inventory.setItem(slot,item(o.icon,o.label,NamedTextColor.WHITE,lore));
            h.left.put(slot,() -> change(p,o,1));
            h.right.put(slot,() -> change(p,o,-1));
            h.shiftLeft.put(slot,() -> change(p,o,10));
            h.shiftRight.put(slot,() -> change(p,o,-10));
        }
        set(h,49,item(Material.ARROW,"Back",NamedTextColor.YELLOW,List.of()),() -> admin(p));
        p.openInventory(inv);
    }

    private void change(Player p,Option o,int dir) {
        var cfg=plugin.getConfig();
        Object value=switch (o.kind) {
            case BOOL -> !cfg.getBoolean(o.path);
            case CHOICE -> {
                int at=o.choices.indexOf(cfg.getString(o.path,o.choices.getFirst()));
                yield o.choices.get(Math.floorMod(at+(dir>0 ? 1 : -1),o.choices.size()));
            }
            case TIME -> {
                LocalTime t=LocalTime.parse(cfg.getString(o.path,"00:00"));
                int minutes=Math.abs(dir)>1 ? 60 : 30;
                yield t.plusMinutes(dir>0 ? minutes : -minutes).toString();
            }
            case INT -> (int)Math.max(o.min,Math.min(o.max,cfg.getInt(o.path)+o.step*dir));
            case NUMBER -> Math.max(o.min,Math.min(o.max,cfg.getDouble(o.path)+o.step*dir));
        };
        if (!plugin.setOption(o.path,value)) p.sendMessage(Component.text("That value isn't allowed.",NamedTextColor.RED));
        settings(p);
    }

    private String show(Option o) {
        var cfg=plugin.getConfig();
        return switch (o.kind) {
            case BOOL -> cfg.getBoolean(o.path) ? "ON" : "OFF";
            case INT -> String.valueOf(cfg.getInt(o.path));
            case NUMBER -> fmt(cfg.getDouble(o.path));
            default -> cfg.getString(o.path,"");
        };
    }

    // ---------------------------------------------------------------- clicks
    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory()!=e.getView().getTopInventory()) return;
        if (h.screen!=Screen.PLAYER && !p.hasPermission("dragonegg.admin")) { p.closeInventory(); return; }
        int slot=e.getRawSlot();
        ClickType c=e.getClick();
        Runnable action=c==ClickType.SHIFT_LEFT ? h.shiftLeft.getOrDefault(slot,h.left.get(slot))
            : c==ClickType.SHIFT_RIGHT ? h.shiftRight.getOrDefault(slot,h.right.get(slot))
            : c.isRightClick() ? h.right.getOrDefault(slot,h.left.get(slot)) : h.left.get(slot);
        if (action!=null) action.run();
    }
    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- helpers
    private static void set(Holder h,int slot,ItemStack item,Runnable action) {
        h.inventory.setItem(slot,item);
        h.left.put(slot,action);
    }
    private static void fill(Inventory inv) {
        ItemStack pane=item(Material.BLACK_STAINED_GLASS_PANE," ",NamedTextColor.BLACK,List.of());
        for (int i=0;i<inv.getSize();i++) inv.setItem(i,pane);
    }
    private static ItemStack item(Material m,String name,NamedTextColor color,List<Component> lore) {
        ItemStack item=new ItemStack(m);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name,color).decoration(TextDecoration.ITALIC,false));
            meta.lore(lore);
        });
        return item;
    }
    private static Component gray(String text) {
        return Component.text(text,NamedTextColor.GRAY).decoration(TextDecoration.ITALIC,false);
    }
    private static Component plain(Component c) { return c.decoration(TextDecoration.ITALIC,false); }
    private static String where(EventState.Point p) { return p.world()+" "+p.bx()+" "+p.by()+" "+p.bz(); }
    private static String fmt(double v) {
        return v==Math.rint(v) ? String.valueOf((long)v) : String.format(Locale.ROOT,"%.2f",v);
    }
}
