package net.playjfg.minievents.events.dragonegg;

import static net.playjfg.minievents.events.dragonegg.EventState.Mode.*;
import static net.playjfg.minievents.events.dragonegg.EventState.Phase.*;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

public final class DragonEggEvent implements CommandExecutor, TabCompleter {
    /** Same name as the old plugin, so eggs already in the world still work. */
    static final String NS="dragoneggteamevent";
    final org.bukkit.plugin.Plugin host;
    private final java.io.File folder;
    private org.bukkit.configuration.file.YamlConfiguration config;
    private final List<org.bukkit.event.Listener> listeners=new ArrayList<>();
    private volatile boolean enabled;

    public DragonEggEvent(org.bukkit.plugin.Plugin host) {
        this.host=host;
        this.folder=new java.io.File(host.getDataFolder(),"dragonegg");
    }
    java.util.logging.Logger getLogger() { return host.getLogger(); }
    java.io.File getDataFolder() { return folder; }
    boolean isEnabled() { return enabled; }
    org.bukkit.configuration.file.YamlConfiguration getConfig() { return config; }
    java.io.InputStream getResource(String name) { return host.getResource("dragonegg/"+name); }
    void saveConfig() {
        try { config.save(new java.io.File(folder,"config.yml")); }
        catch (IOException e) { getLogger().log(Level.WARNING,"Cannot save dragonegg/config.yml",e); }
    }
    /** Creates the config the first time. Copies the old DragonEggTeamEvent files if they exist. */
    private void saveDefaultConfig() throws IOException {
        folder.mkdirs();
        var old=new java.io.File(host.getDataFolder().getParentFile(),"DragonEggTeamEvent");
        for (String name:List.of("config.yml","event-state.yml")) {
            var target=new java.io.File(folder,name);
            var legacy=new java.io.File(old,name);
            if (!target.exists() && legacy.isFile()) {
                java.nio.file.Files.copy(legacy.toPath(),target.toPath());
                getLogger().info("Dragon Egg: imported "+name+" from plugins/DragonEggTeamEvent");
            }
        }
        var file=new java.io.File(folder,"config.yml");
        if (!file.exists()) try (var in=getResource("config.yml")) {
            if (in!=null) java.nio.file.Files.copy(in,file.toPath());
        }
        config=org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
    }
    private void listen(org.bukkit.event.Listener listener) {
        listeners.add(listener);
        Bukkit.getPluginManager().registerEvents(listener,host);
    }

    volatile Settings settings;
    EventState state;
    EventMenu menu;
    Integrations integrations;
    EggVisuals visuals;
    EndVoidRespawn endVoid;
    NamespacedKey eggKey, compassKey, healthKey, placedKey, keepsakeKey;
    final AtomicBoolean refreshing=new AtomicBoolean();
    final Set<UUID> paymentsInMemory=new HashSet<>();
    final Map<UUID, String> seenNames=new ConcurrentHashMap<>();
    private long previousTick, nextRefresh, nextReveal, stillSince, nextGroundCheck, nextSave, nextPayment;
    private long npcReadyAt;
    private EventState.Point stillAt;
    private volatile Item groundItem;
    private UUID materializing;
    private UUID requestedRecipient;
    private volatile boolean persistenceFailed;
    private boolean finishPending, exposeMessage;
    private long nextFinishTry;
    private int refreshCursor;
    /** The current egg id, as text. */
    private volatile String tokenText;
    /** A quick summary every player reads each update (boss bar, holder, ...). Rebuilt every second. */
    record View(UUID holder,boolean live,boolean trophy,UUID team,String glow,
                net.kyori.adventure.text.Component bar,float progress,EventState.Point target,
                Set<UUID> winners,Set<UUID> tagged,Set<UUID> keepsakes,boolean showBar) {}
    private volatile View view=new View(null,false,false,null,null,net.kyori.adventure.text.Component.empty(),
        1f,null,Set.of(),Set.of(),Set.of(),false);
    private final java.util.concurrent.ExecutorService saver=java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t=new Thread(r,"DragonEgg-save"); t.setDaemon(true); return t;
    });
    private final java.util.concurrent.atomic.AtomicLong saveVersion=new java.util.concurrent.atomic.AtomicLong();
    private ScheduledTask tickTask;
    private final Map<UUID, ScheduledTask> playerTasks=new ConcurrentHashMap<>();
    private final Set<UUID> zoneReturning=ConcurrentHashMap.newKeySet();
    private final Set<String> cleaningBlocks=ConcurrentHashMap.newKeySet();
    private OptionalHooks.Tags expansion;

    void enable() {
        enabled=true;
        try {
            saveDefaultConfig();
            settings=new Settings(getConfig());
            try (var resource=getResource("legacy-messages.yml")) {
                if (resource!=null) settings.useLegacyMessageDefaults(
                    org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(resource,java.nio.charset.StandardCharsets.UTF_8)));
            }
            state=new EventState(getDataFolder().toPath().resolve("event-state.yml"));
            state.load();
            tokenText=state.token==null ? null : state.token.toString();
            eggKey=new NamespacedKey(NS,"egg");
            compassKey=new NamespacedKey(NS,"tracker");
            healthKey=new NamespacedKey(NS,"health");
            placedKey=new NamespacedKey(NS,"placed");
            keepsakeKey=new NamespacedKey(NS,"keepsake");
            integrations=new Integrations(this);
            visuals=new EggVisuals(this);
            endVoid=new EndVoidRespawn(this);
            listen(endVoid);
            listen(new EggProtection(this));
            listen(new DragonRespawnGuard(this));
            if (Bukkit.getServer().getPluginManager().isPluginEnabled("JFGWorth")) {
                listen(new OptionalHooks.Worth(this));
            }
            if (Bukkit.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                expansion=new OptionalHooks.Tags(this);
                expansion.register();
            }
            menu=new EventMenu(this);
            listen(menu);
            previousTick=System.currentTimeMillis();
            npcReadyAt=previousTick+settings.seconds("prizes.npc-startup-grace-seconds",1);
            nextReveal=previousTick+settings.seconds("tracking.reveal-seconds",1);
            stillSince=previousTick;
            state.payments.forEach((key,p) -> {
                if (p.inFlight()) getLogger().warning("Uncertain payment "+key+" remains held for reconciliation in event-state.yml");
            });
            synchronized(this) { rebuildView(); }
            tickTask=Bukkit.getGlobalRegionScheduler().runAtFixedRate(host,t -> tick(),1,20);
            Bukkit.getOnlinePlayers().forEach(this::joined);
            getLogger().info("DragonEggTeamEvent enabled, state="+state.phase+", mode="+state.mode);
        } catch (Exception | LinkageError e) {
            disable();
            throw new IllegalStateException("Cannot start the Dragon Egg event: "+e.getMessage(),e);
        }
    }

    synchronized void disable() {
        enabled=false;
        listeners.forEach(org.bukkit.event.HandlerList::unregisterAll);
        listeners.clear();
        if (tickTask!=null) tickTask.cancel();
        for (var task:playerTasks.values()) task.cancel();
        playerTasks.clear();
        if (expansion!=null) expansion.unregister();
        if (visuals!=null) visuals.shutdown();
        saver.shutdown();
        try { saver.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (state!=null && eggKey!=null && !persistenceFailed) saveDurable();
    }

    /**
     * Saves the event in the background, so the server never waits for the disk.
     * If several saves pile up, only the newest one is written.
     */
    private boolean save() {
        rebuildView();
        if (persistenceFailed) return false;
        byte[] copy=state.snapshot();
        long version=saveVersion.incrementAndGet();
        try {
            saver.execute(() -> {
                if (version!=saveVersion.get() || persistenceFailed) return;
                try { EventState.write(state.file,copy,false); }
                catch (IOException e) { failPersistence(e); }
            });
        } catch (java.util.concurrent.RejectedExecutionException shuttingDown) {
            return saveDurable();
        }
        return true;
    }

    /** Saves right now. Used for payments, so no money is ever lost. */
    private boolean saveDurable() {
        rebuildView();
        if (persistenceFailed) return false;
        saveVersion.incrementAndGet();
        try { EventState.write(state.file,state.snapshot(),true); return true; }
        catch (IOException e) { failPersistence(e); return false; }
    }

    private void failPersistence(IOException e) {
        persistenceFailed=true;
        getLogger().log(Level.SEVERE,"Event frozen after a persistence failure. Verify event-state.yml and restart.",e);
    }

    /** Updates the summary players read. */
    private void rebuildView() {
        boolean live=live(), trophy=trophy();
        boolean showBar=state.phase!=IDLE || settings.yes("tracking.bossbar-when-idle");
        float progress=state.phase==RUNNING
            ? (float)Math.max(0.0,Math.min(1.0,(state.end-System.currentTimeMillis())/(double)duration())) : 1f;
        view=new View(state.mode==HELD && (live || trophy) ? state.holder : null,live,trophy,state.team,
            live && state.mode==HELD ? state.ownerName : null,settings.formatted(bar()),progress,trackingPoint(),
            Set.copyOf(state.winners),Set.copyOf(state.tagged),Set.copyOf(state.keepsakes.keySet()),showBar);
    }
    View view() { return view; }

    private void tick() {
        try {
            long now=System.currentTimeMillis();
            refresh(now);
            synchronized(this) {
                if (persistenceFailed) return;
                long step=Math.clamp(now-previousTick,0,2000);
                previousTick=now;
                if (state.phase==RUNNING && now>=state.end) requestFinish(now);
                if (state.phase==RUNNING && !finishPending) {
                    boolean active=state.override.equals("on") || (state.override.equals("auto") && settings.scheduled(now));
                    if (state.active!=active) {
                        state.active=active;
                        if (active) returnDaily();
                        else change(HIDDEN,null,state.point);
                        if (save()) announceTitle(active);
                    }
                    if (live()) {
                        if (state.mode==HIDDEN && requestedRecipient==null) returnDaily();
                        activeTick(now,step);
                    }
                }
                if (state.phase==FINISHED) trophyTick(now);
                placedTimeout(now);
                reconcileGround(now);
                if (!state.staleBlocks.isEmpty() && now>=nextSave) {
                    state.staleBlocks.forEach(this::cleanOldBlock);
                }
                if (now>=nextSave && (state.phase==RUNNING || state.phase==FINISHED)) {
                    nextSave=now+10_000L;
                    save();
                }
                if (now>=nextPayment) {
                    nextPayment=now+2000L;
                    dispatchPayments();
                }
                rebuildView();
            }
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE,"Event tick failed",e);
        }
    }

    private void refresh(long now) {
        if (now<nextRefresh || !integrations.available() || !refreshing.compareAndSet(false,true)) return;
        nextRefresh=now+settings.seconds("event.team-refresh-seconds",2);
        UUID ownerTeam;
        synchronized(this) { ownerTeam=state.team; }
        // Check the egg owner's team every time, and other players a few at a time.
        var online=Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList();
        int batch=Math.min(online.size(),settings.integer("event.team-refresh-batch",1,500));
        List<UUID> players=new ArrayList<>(batch);
        for (int i=0;i<batch;i++) players.add(online.get(Math.floorMod(refreshCursor+i,online.size())));
        refreshCursor=online.isEmpty() ? 0 : Math.floorMod(refreshCursor+batch,online.size());
        Bukkit.getAsyncScheduler().runNow(host,t -> {
            try {
                if (ownerTeam!=null) integrations.readTeam(ownerTeam);
                for (UUID id:players) integrations.read(id);
            } catch (RuntimeException | LinkageError e) {
                getLogger().log(Level.WARNING,"Cannot refresh event team memberships",e);
            } finally { refreshing.set(false); }
        });
    }

    void joined(Player player) {
        UUID id=player.getUniqueId();
        seenNames.put(id,player.getName());
        if (integrations.available()) Bukkit.getAsyncScheduler().runNow(host,t -> {
            try { integrations.read(id); }
            catch (RuntimeException | LinkageError e) { getLogger().log(Level.WARNING,"Cannot load team for "+id,e); }
        });
        int period=settings.integer("tracking.particle-period-ticks",1,200);
        ScheduledTask task=player.getScheduler().runAtFixedRate(host,t-> playerTick(player),null,1,period);
        if (task!=null) {
            var old=playerTasks.put(id,task);
            if (old!=null) old.cancel();
        }
        synchronized(this) {
            if (trophy() && id.equals(state.trophyLeader) && state.mode==DROPPED) {
                change(HIDDEN,null,state.point);
                if (save()) offer(player,state.token,false);
            }
        }
    }

    private void playerTick(Player player) {
        if (!player.isOnline()) return;
        endVoid.afterRespawn(player);
        UUID me=player.getUniqueId();
        View v=view;
        // Most players don't have the egg or anything to claim, so this is quick.
        if (!me.equals(v.holder()) && !v.keepsakes().contains(me) && !hasTaggedItem(player)) {
            visuals.update(player,false,v);
            return;
        }
        synchronized(this) {
            EventState.Point here=EventState.Point.of(player.getLocation());
            UUID id=player.getUniqueId();
            boolean held=carrying(id);
            boolean has=purgeInventory(player,held);
            if (held) {
                boolean zone=live() && blockZone() && settings.safe(here);
                if (zone) returnFromSafeZone(player,id);
                else {
                    state.point=here;
                    if (state.published!=null && !state.published.world().equals(here.world())) state.published=approximate(here);
                }
                if (!has) {
                    if (player.getInventory().firstEmpty()>=0) player.getInventory().addItem(egg());
                    else if (live()) dropTo(here,false);
                    else displayTrophy();
                }
            }
            if (state.keepsakes.containsKey(id)) claim(player,false);
            visuals.update(player,live() && carrying(id),view);
        }
    }
    private void returnFromSafeZone(Player player,UUID id) {
        if (!zoneReturning.add(id)) return;
        tell(player,"safe-zone");
        var last=state.point!=null && !settings.safe(state.point) ? state.point : settings.exposed;
        var destination=last.location();
        if (destination==null || settings.safe(last)) {
            zoneReturning.remove(id);
            removeEggs(player);
            dropTo(settings.initial,true);
            return;
        }
        player.teleportAsync(destination).whenComplete((success,error)->{
            zoneReturning.remove(id);
            if (Boolean.TRUE.equals(success)) player.getScheduler().run(host,t -> {
                var velocity=player.getLocation().getDirection().setY(0)
                    .multiply(-settings.number("restrictions.safe-zone.knockback"));
                player.setVelocity(velocity.setY(.18));
            },null);
        });
    }

    synchronized void quit(Player player) {
        var task=playerTasks.remove(player.getUniqueId());
        if (task!=null) task.cancel();
        zoneReturning.remove(player.getUniqueId());
        if (carrying(player.getUniqueId())) {
            removeEggs(player);
            if (trophy()) displayTrophy();
            else dropTo(EventState.Point.of(player.getLocation()),false);
        } else purgeInventory(player,false);
        if (!state.winners.contains(player.getUniqueId())) seenNames.remove(player.getUniqueId());
        visuals.forget(player);
    }

    private void activeTick(long now,long step) {
        if (state.mode==HELD) {
            Player holder=Bukkit.getPlayer(state.holder);
            if (holder==null) {
                // Offline players get fixed when they join.
                if (now>startup+10_000L) dropTo(state.point,false);
            } else {
                if (state.team!=null && integrations.byPlayer.containsKey(state.holder)
                        && !integrations.member(state.holder,state.team)) {
                    dropTo(state.point,false);
                    return;
                }
                state.earned+=step;
                state.untilReward+=step;
                long interval=settings.seconds("activity.reward-seconds",1);
                if (state.untilReward>=interval) {
                    state.untilReward-=interval;
                    periodicReward();
                    save();
                }
                if (!state.point.near(stillAt,settings.number("tracking.movement-radius"))) {
                    stillAt=state.point;
                    stillSince=now;
                }
                if (now>=nextReveal) {
                    boolean precise=now-stillSince>=settings.seconds("tracking.stationary-seconds",1);
                    state.published=precise ? state.point : approximate(state.point);
                    nextReveal=now+settings.seconds("tracking.reveal-seconds",1);
                    broadcast("reveal", fields(state.published));
                }
                if (now-stillSince>=settings.seconds("tracking.stationary-seconds",1) && state.published!=state.point) {
                    state.published=state.point;
                    if (!state.point.at(lastStationaryReveal)) {
                        lastStationaryReveal=state.point;
                        broadcast("reveal",fields(state.published));
                    }
                }
            }
        }
        if (state.team==null) return;
        var team=integrations.byId.get(state.team);
        if (team==null) return;
        boolean online=team.members().stream().anyMatch(id -> Bukkit.getPlayer(id)!=null);
        if (online) {
            if (state.offlineSince!=0) { state.offlineSince=0; save(); }
        } else if (state.offlineSince==0) {
            state.offlineSince=now; save();
        } else if (state.offlineSince>0 && now-state.offlineSince>=settings.seconds("event.offline-minutes",0)*60L) {
            state.offlineSince=-1;
            dropTo(settings.exposed,true);
        }
    }

    private final long startup=System.currentTimeMillis();
    private EventState.Point lastStationaryReveal;
    private EventState.Point approximate(EventState.Point p) {
        int grid=settings.integer("tracking.approximate-grid",1,100_000);
        return new EventState.Point(p.world(),Math.floorDiv(p.bx(),grid)*grid,Math.floorDiv(p.by(),grid)*grid,
            Math.floorDiv(p.bz(),grid)*grid);
    }

    private void periodicReward() {
        var team=state.team==null ? null : integrations.byId.get(state.team);
        Collection<UUID> members=team==null ? List.of(state.holder) : team.members();
        double multiplier=settings.multiplier(state.earned);
        String currency=settings.text("activity.reward-currency");
        for (UUID member:members) queuePayment(member,currency,settings.number("activity.reward-amount")*multiplier);
        queuePayment(state.holder,"SHARDS",settings.number("activity.holder-shards")*multiplier);
    }

    private void queuePayment(UUID player,String currency,double amount) {
        if (currency.equals("SHARDS")) amount=Math.floor(Math.min(amount,Integer.MAX_VALUE));
        else amount=Math.round(amount*100.0)/100.0;
        if (amount<=0) return;
        // Add to a waiting payment for the same player, so the list stays short.
        for (var e:state.payments.entrySet()) {
            var p=e.getValue();
            if (!p.inFlight() && p.player().equals(player) && p.currency().equals(currency)) {
                double sum=currency.equals("SHARDS") ? Math.min(p.amount()+amount,Integer.MAX_VALUE)
                    : Math.round((p.amount()+amount)*100.0)/100.0;
                e.setValue(new EventState.Payment(player,currency,sum,false));
                return;
            }
        }
        state.payments.put(UUID.randomUUID().toString(),new EventState.Payment(player,currency,amount,false));
    }

    /** Pays up to 20 waiting payments, saving before and after so nothing is paid twice. */
    private void dispatchPayments() {
        if (state.payments.isEmpty()) return;
        List<String> batch=new ArrayList<>();
        for (var e:state.payments.entrySet()) {
            if (batch.size()>=20) break;
            if (!e.getValue().inFlight() && integrations.currencyReady(e.getValue().currency())) batch.add(e.getKey());
        }
        if (batch.isEmpty()) return;
        Map<String,EventState.Payment> due=new LinkedHashMap<>();
        for (String key:batch) {
            var p=state.payments.get(key);
            due.put(key,p);
            state.payments.put(key,new EventState.Payment(p.player(),p.currency(),p.amount(),true));
        }
        if (!saveDurable()) return;
        boolean failed=false;
        for (var e:due.entrySet()) {
            String key=e.getKey();
            var payment=e.getValue();
            try {
                if (integrations.pay(payment.player(),payment.currency(),payment.amount())) state.payments.remove(key);
                else {
                    state.payments.remove(key);
                    state.payments.put(key,payment);
                    failed=true;
                }
            } catch (RuntimeException | LinkageError ex) {
                getLogger().log(Level.SEVERE,"Uncertain payment "+key+" (check the provider before replay)",ex);
            }
        }
        if (failed) nextPayment=System.currentTimeMillis()+10_000L;
        saveDurable();
    }

    synchronized void saleBonus(UUID player,double total) {
        if (settings.button("activity.team-boost","SELL") && teamBoost(player) && integrations.currencyReady("MONEY")) {
            queuePayment(player,"MONEY",total*settings.number("activity.sale-percent")/100.0);
            save();
        }
    }
    boolean teamBoost(UUID player) {
        View v=view;
        return v.live() && v.team()!=null && integrations.member(player,v.team());
    }

    int haste(UUID player) {
        View v=view;
        if (teamBoost(player) && settings.button("activity.team-boost","HASTE")) return settings.integer("activity.haste-level",1,20);
        return v.trophy() && v.winners().contains(player) ? settings.integer("prizes.trophy-haste-level",0,20) : 0;
    }
    boolean hasTag(UUID player) { return view.tagged().contains(player); }
    synchronized boolean live() { return !persistenceFailed && state.phase==RUNNING && state.active && !finishPending; }
    synchronized boolean trophy() { return !persistenceFailed && state.phase==FINISHED && state.trophyEnd>System.currentTimeMillis(); }
    synchronized boolean carrying(UUID id) {
        return !persistenceFailed && state.mode==HELD && id.equals(state.holder) && (live() || trophy());
    }
    boolean restricted(Player p) { View v=view; return v.live() && p.getUniqueId().equals(v.holder()); }
    String currentGlow() { return view.glow(); }
    boolean blockZone() { return settings.button("restrictions.safe-zone.mode","BLOCK_ENTRY"); }

    private void change(EventState.Mode mode,UUID holder,EventState.Point point) {
        if (state.mode==PLACED && state.point!=null && state.token!=null) {
            String oldToken=state.token.toString();
            EventState.Point oldPoint=state.point;
            state.staleBlocks.put(oldToken,oldPoint);
            Bukkit.getGlobalRegionScheduler().execute(host,()->cleanOldBlock(oldToken,oldPoint));
        }
        Item old=groundItem;
        groundItem=null;
        if (old!=null) old.getScheduler().run(host,t -> old.remove(),null);
        state.mode=mode; state.holder=holder; state.point=point; state.token=UUID.randomUUID();
        tokenText=state.token.toString();
        state.published=mode==HELD && point!=null ? approximate(point) : point;
        requestedRecipient=null; materializing=null; nextGroundCheck=0;
        stillSince=System.currentTimeMillis(); stillAt=point; lastStationaryReveal=null;
        nextReveal=stillSince+settings.seconds("tracking.reveal-seconds",1);
    }

    private boolean dropTo(EventState.Point point,boolean announce) {
        change(DROPPED,null,point==null ? settings.initial : point);
        exposeMessage=announce;
        return save();
    }

    private void returnDaily() {
        Player recipient=state.owner==null ? null : Bukkit.getPlayer(state.owner);
        var team=state.team==null ? null : integrations.byId.get(state.team);
        // Right after a restart, team info may still be loading.
        if (state.team!=null && team==null && !integrations.fixture && !integrations.missingTeams.contains(state.team)) return;
        if (state.team!=null && (team==null || !team.members().contains(state.owner)
                || !integrations.member(state.owner,state.team))) recipient=null;
        if (recipient==null && team!=null) recipient=team.members().stream().map(Bukkit::getPlayer)
            .filter(Objects::nonNull).findFirst().orElse(null);
        if (recipient==null) {
            dropTo(state.point,false);
        } else {
            change(HIDDEN,null,state.point);
            offer(recipient,state.token,false);
        }
    }

    private void offer(Player recipient,UUID expected,boolean kill) {
        UUID id=recipient.getUniqueId();
        requestedRecipient=id;
        var task=recipient.getScheduler().run(host,t -> {
            synchronized(this) {
                if (!Objects.equals(expected,state.token) || !id.equals(requestedRecipient)) return;
                requestedRecipient=null;
                if (!recipient.isOnline() || recipient.isDead() || !(live() || trophy())) {
                    if (live()) dropTo(state.point,false);
                    return;
                }
                if (!kill && live() && state.team!=null && !integrations.member(id,state.team)) {
                    dropTo(state.point,false);
                    return;
                }
                if (!give(recipient,kill ? pendingVictim : null,trophy())) {
                    if (trophy()) displayTrophy(); else dropTo(state.point,kill);
                }
            }
        },() -> Bukkit.getGlobalRegionScheduler().execute(host,() -> retiredOffer(expected)));
        if (task==null) retiredOffer(expected);
    }

    private synchronized void retiredOffer(UUID expected) {
        if (!Objects.equals(expected,state.token) || requestedRecipient==null) return;
        requestedRecipient=null;
        if (trophy()) displayTrophy(); else if (live()) dropTo(state.point,false);
    }

    private record Victim(String name,EventState.Point point) {}
    private Victim pendingVictim;
    private boolean give(Player player,Victim victim,boolean trophy) {
        UUID id=player.getUniqueId();
        var group=integrations.cached(id);
        if (!trophy && group==null && settings.yes("event.require-team")) {
            tell(player,"team-needed");
            if (integrations.available()) Bukkit.getAsyncScheduler().runNow(host,t -> {
                try { integrations.read(id); } catch (RuntimeException | LinkageError ignored) {}
            });
            return false;
        }
        var pos=EventState.Point.of(player.getLocation());
        if (!trophy && blockZone() && settings.safe(pos)) { tell(player,"safe-zone"); return false; }
        if (player.getInventory().firstEmpty()<0) { tell(player,"inventory-full"); return false; }
        UUID previous=state.owner;
        UUID newTeam=group==null ? null : group.id();
        boolean takeover=!Objects.equals(state.team,newTeam) || (state.team==null && !Objects.equals(previous,id));
        boolean acquired=!id.equals(previous);
        change(HELD,id,pos);
        if (!trophy) {
            if (takeover) { state.earned=0; state.untilReward=0; state.offlineSince=0; }
            state.owner=id; state.ownerName=player.getName();
            state.team=newTeam; state.teamName=group==null ? "" : group.name();
        }
        if (!save()) return false;
        player.getInventory().addItem(egg());
        if (!trophy && (victim!=null || acquired)) {
            var params=fields(pos);
            if (victim!=null) params.put("previous",victim.name);
            broadcast(victim!=null ? "robbery" : "capture",params);
            visuals.capture(victim==null ? pos : victim.point);
        }
        return true;
    }

    synchronized void death(Player player,Player killer,boolean fromVoid) {
        if (!carrying(player.getUniqueId())) return;
        removeEggs(player);
        visuals.clearCarrier(player);
        if (trophy()) { displayTrophy(); return; }
        state.earned=0; state.untilReward=0;
        var pos=EventState.Point.of(player.getLocation());
        if (killer!=null && !killer.getUniqueId().equals(player.getUniqueId())) {
            pendingVictim=new Victim(player.getName(),pos);
            change(HIDDEN,null,fromVoid ? voidFallback() : pos);
            if (save()) offer(killer,state.token,true);
        } else if (fromVoid) dropTo(voidFallback(),true);
        else dropTo(pos,false);
    }

    synchronized void voided(Item item) {
        if (validGround(item)) dropTo(voidFallback(),true);
    }
    private EventState.Point voidFallback() {
        if (!settings.button("locations.void-destination","SPAWN")) return settings.exposed;
        var world=Bukkit.getWorld(settings.initial.world());
        return world==null ? settings.exposed : EventState.Point.of(world.getSpawnLocation());
    }
    synchronized void dropped(Player player,Item item) {
        if (!carrying(player.getUniqueId()) || !current(item.getItemStack())) return;
        visuals.clearCarrier(player);
        if (trophy()) { displayTrophy(); return; }
        dropTo(EventState.Point.of(item.getLocation()),false);
    }
    synchronized void pick(Player player,Item item) {
        if (validGround(item) && (live() || trophyAllowed(player))) {
            if (give(player,null,trophy())) item.remove();
        }
        else if (!current(item.getItemStack())) item.remove();
    }
    synchronized boolean validGround(Item item) {
        return state.mode==DROPPED && current(item.getItemStack())
            && (groundItem==null || item.getUniqueId().equals(groundItem.getUniqueId()));
    }
    private boolean trophyAllowed(Player p) {
        return trophy() && p.getUniqueId().equals(state.trophyLeader);
    }
    synchronized boolean canPlace(Player p,ItemStack item) {
        return settings.yes("restrictions.allow-place") && carrying(p.getUniqueId()) && current(item)
            && !settings.safe(EventState.Point.of(p.getLocation()));
    }
    /** A placed egg turns back into an item after a few minutes, so nobody can hide it. */
    private void placedTimeout(long now) {
        if (state.mode!=PLACED || !live()) return;
        long limit=settings.seconds("restrictions.placed-minutes",1)*60L;
        if (now-stillSince>=limit) dropTo(state.point,true);
    }
    synchronized void placed(Player p,Block block,ItemStack item) {
        if (!canPlace(p,item)) return;
        visuals.clearCarrier(p);
        change(PLACED,null,EventState.Point.of(block.getLocation()));
        if (save()) mark(block,state.token.toString());
    }
    synchronized void breakPlaced(Player p,Block block) {
        if (currentPlaced(block) && (live() || trophyAllowed(p))) give(p,null,trophy());
    }
    synchronized boolean currentPlaced(Block block) {
        return state.mode==PLACED && block.getType()==Material.DRAGON_EGG && state.point!=null
            && state.point.at(EventState.Point.of(block.getLocation())) && state.token.toString().equals(marker(block));
    }
    synchronized boolean recordedBlock(Block block) {
        return block.getType()==Material.DRAGON_EGG && (marker(block)!=null
            || (state.mode==PLACED && state.point.at(EventState.Point.of(block.getLocation()))));
    }
    private String blockId(Block b) { return b.getX()+":"+b.getY()+":"+b.getZ(); }
    private String marker(Block block) {
        var pdc=block.getChunk().getPersistentDataContainer();
        var container=pdc.get(placedKey,PersistentDataType.TAG_CONTAINER);
        return container==null ? null : container.get(new NamespacedKey(NS,"b"+blockId(block).replace(':','_')),PersistentDataType.STRING);
    }
    private void mark(Block block,String token) {
        var pdc=block.getChunk().getPersistentDataContainer();
        var container=pdc.get(placedKey,PersistentDataType.TAG_CONTAINER);
        if (container==null) container=pdc.getAdapterContext().newPersistentDataContainer();
        var key=new NamespacedKey(NS,"b"+blockId(block).replace(':','_'));
        if (token!=null) container.set(key,PersistentDataType.STRING,token);
        else container.remove(key);
        if (container.isEmpty()) pdc.remove(placedKey); else pdc.set(placedKey,PersistentDataType.TAG_CONTAINER,container);
    }

    private void cleanOldBlock(String token,EventState.Point point) {
        if (!cleaningBlocks.add(token)) return;
        inRegion(point,loc -> {
            synchronized(this) {
                cleaningBlocks.remove(token);
                if (!state.staleBlocks.containsKey(token) || persistenceFailed) return;
                Block block=loc.getBlock();
                if (token.equals(marker(block))) {
                    if (block.getType()==Material.DRAGON_EGG) block.setType(Material.AIR,false);
                    mark(block,null);
                }
                state.staleBlocks.remove(token);
                save();
            }
        },() -> cleaningBlocks.remove(token));
    }

    private void inRegion(EventState.Point point,Consumer<Location> action,Runnable failed) {
        Location loc=point==null ? null : point.location();
        if (loc==null || loc.getBlockY()<loc.getWorld().getMinHeight() || loc.getBlockY()>=loc.getWorld().getMaxHeight()) {
            failed.run(); return;
        }
        loc.getWorld().getChunkAtAsync(loc.getBlockX()>>4,loc.getBlockZ()>>4,true).whenComplete((chunk,error) -> {
            if (!isEnabled()) return;
            if (error!=null) { failed.run(); return; }
            Bukkit.getRegionScheduler().execute(host,loc,() -> action.accept(loc));
        });
    }

    private void reconcileGround(long now) {
        if (persistenceFailed || now<nextGroundCheck || (state.mode!=DROPPED && state.mode!=PLACED) || state.point==null) return;
        nextGroundCheck=now+3000;
        UUID token=state.token;
        if (state.mode==DROPPED && groundItem!=null) {
            Item existing=groundItem;
            boolean accepted=existing.getScheduler().execute(host,() -> {
                synchronized(this) {
                    if (!token.equals(state.token) || existing!=groundItem) return;
                    if (!existing.isValid() || existing.isDead()) groundItem=null;
                    else {
                        var loc=existing.getLocation();
                        if (loc.getY()<loc.getWorld().getMinHeight()) voided(existing);
                        else state.point=EventState.Point.of(loc);
                    }
                }
            },null,1);
            if (!accepted) groundItem=null;
            return;
        }
        if (token.equals(materializing)) return;
        materializing=token;
        inRegion(state.point,loc -> {
            synchronized(this) {
                if (!token.equals(state.token) || persistenceFailed) return;
                materializing=null;
                if (state.mode==PLACED) {
                    Block b=loc.getBlock();
                    if (b.getType()==Material.DRAGON_EGG && token.toString().equals(marker(b))) return;
                    if (!b.getType().isAir()) { dropTo(settings.exposed,true); return; }
                    b.setType(Material.DRAGON_EGG,false);
                    mark(b,token.toString());
                    return;
                }
                for (var entity:loc.getChunk().getEntities()) if (entity instanceof Item item && tagged(item.getItemStack())) {
                    if (current(item.getItemStack()) && groundItem==null) groundItem=item;
                    else item.remove();
                }
                if (groundItem!=null) return;
                Location safe=safeGround(loc);
                if (safe==null) {
                    getLogger().warning("No safe ground near configured egg location "+fields(state.point).get("coords"));
                    if (!state.point.at(settings.exposed)) dropTo(settings.exposed,true);
                    return;
                }
                state.point=EventState.Point.of(safe);
                if (!save()) return;
                groundItem=safe.getWorld().dropItem(safe,egg(),item -> {
                    item.setInvulnerable(true); item.setUnlimitedLifetime(true);
                    item.setWillAge(false); item.setCanMobPickup(false);
                    item.setPickupDelay(settings.integer("activity.ground-pickup-delay-ticks",0,200));
                    item.setVelocity(new Vector());
                });
                if (exposeMessage) { exposeMessage=false; broadcast("exposed",fields(state.point)); }
            }
        },() -> {
            synchronized(this) {
                if (token.equals(materializing)) materializing=null;
                if (token.equals(state.token) && !state.point.at(settings.exposed)) dropTo(settings.exposed,true);
            }
        });
    }
    private Location safeGround(Location loc) {
        var world=loc.getWorld();
        int radius=settings.integer("locations.safe-search-radius",0,16);
        int x=loc.getBlockX(), z=loc.getBlockZ();
        for (int off=0;off<=radius;off++) {
            for (int dx=-off;dx<=off;dx++) for (int dz=-off;dz<=off;dz++) {
                if (Math.max(Math.abs(dx),Math.abs(dz))!=off || ((x+dx)>>4)!=(x>>4) || ((z+dz)>>4)!=(z>>4)) continue;
                int first=Math.min(world.getMaxHeight()-2,loc.getBlockY());
                int top=world.getBlockAt(x+dx,first,z+dz).getType().isAir() ? first
                    : Math.min(world.getMaxHeight()-2,world.getHighestBlockYAt(x+dx,z+dz)+1);
                for (int y=top;y>world.getMinHeight();y--) {
                    var floor=world.getBlockAt(x+dx,y-1,z+dz);
                    if (!floor.getType().isSolid() || Set.of(Material.CACTUS,Material.MAGMA_BLOCK).contains(floor.getType())) continue;
                    var feet=world.getBlockAt(x+dx,y,z+dz);
                    if (!feet.getType().isAir() || !world.getBlockAt(x+dx,y+1,z+dz).getType().isAir()) continue;
                    return new Location(world,x+dx+.5,y+.10,z+dz+.5);
                }
            }
        }
        return null;
    }

    boolean tagged(ItemStack item) {
        return item!=null && item.getType()==Material.DRAGON_EGG
            && item.getPersistentDataContainer().has(eggKey,PersistentDataType.STRING);
    }
    boolean current(ItemStack item) {
        String token=tokenText;
        return tagged(item) && token!=null && token.equals(item.getPersistentDataContainer().get(eggKey,PersistentDataType.STRING));
    }
    private boolean hasTaggedItem(Player p) {
        for (ItemStack item:p.getInventory().getContents()) if (tagged(item)) return true;
        return tagged(p.getItemOnCursor());
    }
    ItemStack egg() {
        var item=new ItemStack(Material.DRAGON_EGG);
        item.editMeta(meta -> { meta.displayName(settings.component("egg-name",Map.of())); meta.setMaxStackSize(1); });
        item.editPersistentDataContainer(pdc->pdc.set(eggKey,PersistentDataType.STRING,state.token.toString()));
        return item;
    }
    private boolean purgeInventory(Player p,boolean keepOne) {
        var inv=p.getInventory();
        boolean found=false;
        for (int slot=0;slot<inv.getSize();slot++) {
            var item=inv.getItem(slot);
            if (!tagged(item)) continue;
            if (keepOne && !found && current(item) && (slot<36 || slot==40)) {
                if (item.getAmount()!=1) { item.setAmount(1); inv.setItem(slot,item); }
                found=true;
            } else inv.setItem(slot,null);
        }
        if (tagged(p.getItemOnCursor())) p.setItemOnCursor(null);
        return found;
    }
    void removeEggs(Player p) { purgeInventory(p,false); }

    private long duration() { return Duration.ofDays(settings.integer("event.days",1,365)).toMillis(); }
    private void requestFinish(long now) {
        if (finishPending || state.phase!=RUNNING && state.phase!=PAUSED || now<nextFinishTry) return;
        finishPending=true;
        UUID expected=state.cycle, team=state.team;
        if (team==null) { finish(now,null); return; }
        Bukkit.getAsyncScheduler().runNow(host,t -> {
            try {
                var members=integrations.readTeam(team);
                Bukkit.getGlobalRegionScheduler().execute(host,() -> {
                    synchronized(this) {
                        if (Objects.equals(expected,state.cycle) && finishPending) finish(now,members);
                    }
                });
            } catch (RuntimeException | LinkageError e) {
                getLogger().log(Level.WARNING,"Cannot finalize event while team data is unavailable, retrying in 60s",e);
                synchronized(this) {
                    if (Objects.equals(expected,state.cycle)) { finishPending=false; nextFinishTry=System.currentTimeMillis()+60_000L; }
                }
            }
        });
    }
    private void finish(long now,Integrations.Team winner) {
        finishPending=false;
        state.phase=FINISHED; state.active=false; state.finishedAt=now;
        change(HIDDEN,null,state.point);
        state.winners.clear(); state.winnerNames.clear();
        if (winner==null || winner.members().isEmpty()) {
            state.trophyEnd=0; state.trophyLeader=null; state.team=null; state.teamName="";
            if (save()) broadcast("no-winner",Map.of());
            return;
        }
        state.team=winner.id(); state.teamName=winner.name(); state.trophyLeader=winner.leader();
        state.trophyEnd=now+Duration.ofDays(settings.integer("event.trophy-days",0,365)).toMillis();
        state.npcEnd=now+Duration.ofDays(settings.integer("prizes.npc-days",0,365)).toMillis();
        state.npcsCreated=false;
        state.winners.addAll(winner.members());
        for (UUID member:winner.members()) {
            state.keepsakes.computeIfAbsent(member,id->new ArrayList<>()).add(new EventState.Keepsake(UUID.randomUUID(),winner.name(),now));
            String name=seenNames.get(member);
            if (name==null) name=Bukkit.getOfflinePlayer(member).getName();
            state.winnerNames.put(member,Objects.toString(name,""));
        }
        String currency=settings.text("prizes.currency");
        int scale=currency.equals("SHARDS") ? 1 : 100;
        long total=Math.round(settings.number("prizes.total")*scale);
        long share=total/winner.members().size(), remainder=total%winner.members().size();
        for (UUID member:winner.members()) queuePayment(member,currency,(share+(remainder-->0 ? 1 : 0))/(double)scale);
        state.tagged.addAll(state.winners);
        if (!save()) return;
        broadcast("winner",fields(state.point));
        for (UUID member:state.winners) dispatchConfigured("prizes.tag-commands",member);
        if (trophy()) {
            var leader=Bukkit.getPlayer(state.trophyLeader);
            if (leader==null) displayTrophy(); else offer(leader,state.token,false);
        }
    }
    private void trophyTick(long now) {
        if (trophy() && state.mode==HIDDEN && requestedRecipient==null) displayTrophy();
        if (!trophy() && state.mode!=HIDDEN) { change(HIDDEN,null,state.point); save(); }
        if (now<npcReadyAt) return;
        if (!state.npcsCreated && now<state.npcEnd && !state.winners.isEmpty()) {
            for(UUID id:state.winners) dispatchConfigured("prizes.npc-create-commands",id);
            state.npcsCreated=true; save();
        } else if (state.npcsCreated && now>=state.npcEnd) {
            for(UUID id:state.winners) dispatchConfigured("prizes.npc-remove-commands",id);
            state.npcsCreated=false; save();
        }
    }
    private void displayTrophy() { if (trophy()) dropTo(settings.initial,false); }
    private void dispatchConfigured(String path,UUID id) {
        var commands=settings.strings(path);
        if (commands.isEmpty()) return;
        String player=state.winnerNames.getOrDefault(id,"");
        String safePlayer=player.matches("[A-Za-z0-9_]{1,16}") ? player : "";
        String safeTeam=state.teamName.replaceAll("[^\\p{L}\\p{N}_-]","_");
        String npc="de_"+id.toString().replace("-","").substring(0,12);
        for (String command:commands) {
            if (command.contains("{player}") && safePlayer.isEmpty()) continue;
            String line=command.replace("{uuid}",id.toString()).replace("{player}",safePlayer)
                .replace("{team}",safeTeam).replace("{npc}",npc);
            Runnable run=()->{
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(),line.replaceFirst("^/",""))) {
                    getLogger().warning("Configured "+path+" did not complete for "+id);
                }
            };
            if (Bukkit.isGlobalTickThread()) run.run();
            else Bukkit.getGlobalRegionScheduler().execute(host,run);
        }
    }
    private void claim(Player player,boolean manual) {
        UUID id=player.getUniqueId();
        var pending=state.keepsakes.get(id);
        if (pending==null || pending.isEmpty()) { if (manual) tell(player,"no-claim"); return; }
        var gift=pending.getFirst();
        boolean alreadyReceived=Arrays.stream(player.getInventory().getContents()).anyMatch(item->item!=null &&
            gift.id().toString().equals(item.getPersistentDataContainer().get(keepsakeKey,PersistentDataType.STRING)));
        if (!alreadyReceived && player.getInventory().firstEmpty()<0) { if (manual) tell(player,"inventory-full"); return; }
        Material material=Material.matchMaterial(settings.text("prizes.keepsake-material"));
        if (material==null || !material.isItem() || material.isAir()) material=Material.DRAGON_HEAD;
        var params=fields(state.point);
        params.put("team",gift.team());
        params.put("date",Instant.ofEpochMilli(gift.wonAt()).atZone(settings.zone).toLocalDate().toString());
        var souvenir=new ItemStack(material);
        souvenir.editMeta(meta->{ meta.displayName(settings.component("trophy-name",params));
            meta.lore(List.of(settings.component("trophy-lore",params))); });
        souvenir.editPersistentDataContainer(data->data.set(keepsakeKey,PersistentDataType.STRING,gift.id().toString()));
        if (!alreadyReceived && !player.getInventory().addItem(souvenir).isEmpty()) return;
        player.saveData();
        pending.removeFirst();
        if (pending.isEmpty()) state.keepsakes.remove(id);
        if (save()) tell(player,"claimed");
    }

    private EventState.Point trackingPoint() { return state.mode==HIDDEN ? null : state.point; }
    private Map<String,String> fields(EventState.Point p) {
        Map<String,String> out=new HashMap<>();
        String unknown=settings.text("messages.unknown");
        out.put("mode",settings.text("messages.mode-"+state.mode.name().toLowerCase(Locale.ROOT)));
        out.put("phase",settings.text("messages.phase-"+state.phase.name().toLowerCase(Locale.ROOT)));
        out.put("team",state.teamName.isBlank() ? settings.text("messages.unowned") : state.teamName);
        out.put("player",state.ownerName.isBlank() ? unknown : state.ownerName);
        out.put("world",p==null ? unknown : worldLabel(p));
        out.put("coords",p==null ? unknown : p.bx()+" "+p.by()+" "+p.bz());
        out.put("multiplier",java.math.BigDecimal.valueOf(settings.multiplier(state.earned)).stripTrailingZeros().toPlainString());
        return out;
    }
    private String worldLabel(EventState.Point p) {
        var w=Bukkit.getWorld(p.world());
        if (w==null) return p.world();
        String key=switch(w.getEnvironment()) {
            case NORMAL -> "world-overworld"; case NETHER -> "world-nether"; case THE_END -> "world-end"; default -> "";
        };
        return key.isEmpty()?p.world():settings.text("messages."+key);
    }
    private String bar() {
        String key=state.phase==IDLE || persistenceFailed ? "bar-idle" : trophy() ? "bar-trophy" :
            state.mode==HELD ? "bar-held" : state.mode==HIDDEN ? "bar-hidden" : "bar-ground";
        return settings.message(key,fields(state.mode==HELD ? state.published : state.point));
    }
    private final Map<String,Long> lastTold=new ConcurrentHashMap<>();
    /** Some messages show in the action bar instead of chat, max once every 2 seconds. */
    void tell(CommandSender sender,String key) {
        var message=settings.component(key,Map.of());
        if (sender instanceof Player player && settings.strings("message-style.action-bar").contains(key)) {
            long now=System.currentTimeMillis();
            String id=player.getUniqueId()+key;
            Long last=lastTold.get(id);
            if (last!=null && now-last<2000L) return;
            lastTold.put(id,now);
            if (lastTold.size()>5000) lastTold.clear();
            player.sendActionBar(message);
            return;
        }
        sender.sendMessage(message);
    }
    void broadcast(String key,Map<String,String> args) {
        var component=settings.component(key,args);
        Bukkit.getGlobalRegionScheduler().execute(host,()->Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(component)));
    }
    private void announceTitle(boolean open) {
        String edge=open?"open":"closed";
        var title=net.kyori.adventure.title.Title.title(settings.component("title-"+edge,Map.of()),settings.component("subtitle-"+edge,Map.of()));
        for (Player p:Bukkit.getOnlinePlayers()) p.getScheduler().run(host,t -> p.showTitle(title),null);
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        synchronized(this) {
            if (settings==null || state==null) return false;
            if (args.length==0 && sender instanceof Player p) {
                menu.open(p);
                return true;
            }
            String action=args.length==0?"status":settings.commands.getOrDefault(args[0].toLowerCase(Locale.ROOT),"help");
            switch (action) {
                case "status" -> sender.sendMessage(settings.component("status",fields(state.mode==HELD ? state.published : trackingPoint())));
                case "compass","claim" -> {
                    if (!(sender instanceof Player p)) tell(sender,"player-only");
                    else if (action.equals("compass")) buy(p); else claim(p,true);
                }
                case "help" -> {
                    var params=new HashMap<String,String>();
                    settings.commands.forEach((key,value)->params.putIfAbsent(value,key));
                    params.put("command",label);
                    params.put("stop", "finish".equals(settings.commands.get("stop")) ? "stop" : params.get("finish"));
                    sender.sendMessage(settings.component("help",params));
                    if (sender.hasPermission("dragonegg.admin")) {
                        sender.sendMessage(settings.component("admin-help",params));
                        sender.sendMessage(EventDiagnostics.line("/"+label+" "+params.get("test"), "أوامر اختبار الأفنت"));
                    }
                }
                case "test" -> {
                    if (!sender.hasPermission("dragonegg.admin")) tell(sender,"no-permission");
                    else {
                        String test=args.length>1 ? args[1].toLowerCase(Locale.ROOT) : "";
                        String time=args.length>2 ? args[2] : null;
                        String root="/"+label+" "+args[0];
                        Bukkit.getGlobalRegionScheduler().execute(host,()->diagnose(sender,root,test,time));
                    }
                }
                default -> {
                    if (!sender.hasPermission("dragonegg.admin")) tell(sender,"no-permission");
                    else {
                        String value=args.length>1 ? args[1].toLowerCase(Locale.ROOT) : "";
                        UUID player=sender instanceof Player p ? p.getUniqueId() : null;
                        EventState.Point origin=sender instanceof Player p ? EventState.Point.of(p.getLocation()) : settings.initial;
                        Bukkit.getGlobalRegionScheduler().execute(host,()->admin(sender,action,value,player,origin));
                    }
                }
            }
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String label,String[] args) {
        if (settings==null) return List.of();
        if (args.length==1) return settings.commands.entrySet().stream()
            .filter(e -> sender.hasPermission("dragonegg.admin") || Set.of("status","compass","claim").contains(e.getValue()))
            .map(Map.Entry::getKey).filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length==2 && sender.hasPermission("dragonegg.admin")) {
            return switch (settings.commands.getOrDefault(args[0].toLowerCase(Locale.ROOT),"")) {
                case "reset" -> List.of("confirm"); case "activity" -> List.of("auto","on","off");
                case "test" -> EventDiagnostics.TESTS.stream().filter(t->t.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
                default -> List.of();
            };
        }
        return List.of();
    }
    private synchronized void diagnose(CommandSender sender,String root,String test,String time) {
        switch (test) {
            case "clock" -> EventDiagnostics.clock(sender,settings,root,time);
            case "trade" -> EventDiagnostics.trade(sender);
            case "steps" -> EventDiagnostics.steps(sender);
            case "smp" -> EventDiagnostics.smp(sender);
            case "check" -> {
                sender.sendMessage(EventDiagnostics.line("Event",state.phase+" / "+state.mode+" / "+state.override));
                sender.sendMessage(EventDiagnostics.line("Teams ("+settings.text("event.team-provider")+")",
                        EventDiagnostics.result(integrations.available())));
                sender.sendMessage(EventDiagnostics.line("Currency",EventDiagnostics.result(readyForEvent())));
                sender.sendMessage(EventDiagnostics.line("Locations",
                        EventDiagnostics.result(settings.initial.location()!=null && settings.exposed.location()!=null)));
                sender.sendMessage(EventDiagnostics.line("Journal",persistenceFailed ? "ERROR" : "OK"));
                sender.sendMessage(EventDiagnostics.line("Dragon respawn guard",
                        settings.yes("restrictions.prevent-dragon-respawn") ? "ON" : "OFF"));
            }
            default -> sender.sendMessage(EventDiagnostics.line(root,"check | clock [HH:mm] | trade | steps | smp"));
        }
    }
    private synchronized void admin(CommandSender sender,String action,String value,UUID player,EventState.Point origin) {
        if (persistenceFailed) { tell(sender,"failed"); return; }
        long now=System.currentTimeMillis();
        switch (action) {
            case "start" -> {
                List<String> problems=new ArrayList<>();
                if (state.phase!=IDLE) problems.add("The event is already "+state.phase+". Reset it first.");
                if (!integrations.available()) problems.add("Teams unavailable: JFGDatabase isn't loaded (or set event.team-provider).");
                if (settings.initial.location()==null) problems.add("Egg spawn world '"+settings.initial.world()+"' doesn't exist. Set it again in /degg.");
                if (settings.exposed.location()==null) problems.add("Fallback world '"+settings.exposed.world()+"' doesn't exist. Set it again in /degg.");
                if (problems.isEmpty() && !readyForEvent()) problems.add(currencyProblem());
                if (!problems.isEmpty()) { explain(sender,problems); return; }
                state.phase=RUNNING; state.cycle=UUID.randomUUID(); state.end=settings.eventEnd(now);
                state.active=false; state.override="auto"; state.team=null; state.owner=null;
                state.ownerName=""; state.teamName=""; state.earned=0; state.untilReward=0; state.offlineSince=0;
                change(HIDDEN,null,settings.initial);
            }
            case "pause" -> {
                if (state.phase!=RUNNING || finishPending) { tell(sender,"failed"); return; }
                state.phase=PAUSED; state.pausedAt=now; state.active=false; change(HIDDEN,null,state.point);
                announceTitle(false);
            }
            case "resume" -> {
                if (state.phase!=PAUSED || finishPending) { tell(sender,"failed"); return; }
                state.phase=RUNNING; state.end+=now-state.pausedAt; state.pausedAt=0; state.active=false;
            }
            case "reset" -> {
                if (!value.equals("confirm")) { tell(sender,"failed"); return; }
                if (state.npcsCreated) for (UUID id:state.winners) dispatchConfigured("prizes.npc-remove-commands",id);
                state.phase=IDLE; state.active=false; state.cycle=null; state.trophyEnd=0; state.override="auto";
                state.npcEnd=0; state.npcsCreated=false; finishPending=false;
                state.team=null; state.owner=null; state.teamName=""; state.ownerName="";
                state.earned=0; state.untilReward=0; change(HIDDEN,null,settings.initial);
            }
            case "recall" -> {
                if (!(live() || trophy())) { tell(sender,"failed"); return; }
                dropTo(live()?origin:settings.initial,true);
            }
            case "activity" -> {
                if (!Set.of("auto","on","off").contains(value)) { tell(sender,"failed"); return; }
                if (state.phase!=RUNNING) {
                    explain(sender,List.of(state.phase==PAUSED ? "The event is paused. Click Resume first."
                        : "The event isn't running. Click START first (it tells you if something is missing)."));
                    return;
                }
                state.override=value;
            }
            case "finish" -> {
                if (state.phase!=RUNNING && state.phase!=PAUSED) { tell(sender,"failed"); return; }
                requestFinish(now); return;
            }
            default -> { return; }
        }
        if (save()) broadcast(action.equals("activity")?"active":action,Map.of());
    }
    private void explain(CommandSender sender,List<String> problems) {
        sender.sendMessage(net.kyori.adventure.text.Component.text("Can't do that:",net.kyori.adventure.text.format.NamedTextColor.RED));
        for (String line:problems) sender.sendMessage(net.kyori.adventure.text.Component.text(" • "+line,
            net.kyori.adventure.text.format.NamedTextColor.GRAY));
    }
    private String currencyProblem() {
        Set<String> missing=new LinkedHashSet<>();
        if (settings.number("activity.reward-amount")>0) missing.add(settings.text("activity.reward-currency"));
        if (settings.number("activity.holder-shards")>0) missing.add("SHARDS");
        if (settings.number("prizes.total")>0) missing.add(settings.text("prizes.currency"));
        if (settings.number("tracking.compass-price")>0) missing.add(settings.text("tracking.compass-currency"));
        missing.removeIf(integrations::currencyReady);
        if (missing.contains("SHARDS")) return "Shards aren't working: JFGCore (crates/shards module) isn't loaded. Or switch the currencies to MONEY in All settings.";
        if (missing.contains("MONEY")) return "MONEY needs Vault with an economy plugin. Or switch the currencies to SHARDS in All settings.";
        return "A currency isn't ready. Run Check setup.";
    }
    private boolean readyForEvent() {
        List<String> required=new ArrayList<>();
        if (settings.number("activity.reward-amount")>0) required.add(settings.text("activity.reward-currency"));
        if (settings.number("activity.holder-shards")>0) required.add("SHARDS");
        if (settings.number("prizes.total")>0) required.add(settings.text("prizes.currency"));
        if (settings.number("tracking.compass-price")>0) required.add(settings.text("tracking.compass-currency"));
        if (required.stream().anyMatch(c -> !integrations.currencyReady(c))) {
            getLogger().warning("Event start requires a working configured currency provider.");
            return false;
        }
        if (settings.button("activity.team-boost","SELL") && (!Bukkit.getPluginManager().isPluginEnabled("JFGWorth")
                || !integrations.currencyReady("MONEY"))) {
            // Don't stop the event: use HASTE instead and warn in console.
            getLogger().warning("SELL boost needs JFGWorth + Vault, which aren't working. Team boost switched to HASTE.");
            setOption("activity.team-boost","HASTE");
        }
        return true;
    }

    // ---- Used by the menus ----
    /** Runs an admin button (start, pause, resume, finish, reset, recall, activity). */
    void menuAction(Player p,String action,String value) {
        UUID id=p.getUniqueId();
        EventState.Point origin=EventState.Point.of(p.getLocation());
        Bukkit.getGlobalRegionScheduler().execute(host,()->admin(p,action,value,id,origin));
    }
    void menuCheck(Player p) { Bukkit.getGlobalRegionScheduler().execute(host,()->diagnose(p,"/degg test","check",null)); }
    void menuBuy(Player p) { synchronized(this) { buy(p); } }
    void menuClaim(Player p) { synchronized(this) { claim(p,true); } }
    synchronized String menuStatus() {
        return state.phase+" / "+state.mode+" / activity "+state.override+(persistenceFailed ? " / SAVE ERROR" : "");
    }
    synchronized EventState.Phase phase() { return state.phase; }
    synchronized String override() { return state.override; }

    /** Changes one setting and saves it. Returns false (and undoes it) if the value is wrong. */
    synchronized boolean setOption(String path,Object value) {
        Object old=getConfig().get(path);
        getConfig().set(path,value);
        try {
            Settings next=new Settings(getConfig());
            try (var resource=getResource("legacy-messages.yml")) {
                if (resource!=null) next.useLegacyMessageDefaults(org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(resource,java.nio.charset.StandardCharsets.UTF_8)));
            }
            settings=next;
            saveConfig();
            rebuildView();
            return true;
        } catch (Exception e) {
            getConfig().set(path,old);
            getLogger().warning("Rejected setting "+path+"="+value+": "+e.getMessage());
            return false;
        }
    }
    boolean setLocation(String path,Location loc) {
        var map=new LinkedHashMap<String,Object>();
        map.put("world",loc.getWorld().getName());
        map.put("x",loc.getBlockX()+0.5); map.put("y",(double)loc.getBlockY()); map.put("z",loc.getBlockZ()+0.5);
        return setOption(path,map);
    }
    private void buy(Player player) {
        UUID id=player.getUniqueId();
        if (player.getInventory().firstEmpty()<0) { tell(player,"inventory-full"); return; }
        if (!paymentsInMemory.add(id)) return;
        String currency=settings.text("tracking.compass-currency");
        double cost=settings.number("tracking.compass-price");
        try {
            if (!integrations.charge(id,currency,cost)) { tell(player,"insufficient-funds"); return; }
            var item=new ItemStack(Material.COMPASS);
            item.editMeta(m->{m.displayName(settings.component("tracker-name",Map.of()));m.lore(List.of(settings.component("tracker-lore",Map.of())));m.setMaxStackSize(1);});
            item.editPersistentDataContainer(pdc->pdc.set(compassKey,PersistentDataType.BYTE,(byte)1));
            if (!player.getInventory().addItem(item).isEmpty()) {
                queuePayment(id,currency,cost); save(); tell(player,"inventory-full"); return;
            }
            tell(player,"tracker-bought");
        } finally { paymentsInMemory.remove(id); }
    }
}
