package net.playjfg.bosses.stats;

import net.playjfg.bosses.config.DatabaseSettings;
import net.playjfg.bosses.reward.BossRewardService.Ranked;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Player stats and leaderboards. Reading them never touches the database: online players, totals and leaderboards are kept in
 * memory. Every change goes into memory right away and into a queue, which one background task at a time saves in one go. If
 * the database can't be reached the queue waits and is tried again, so a short outage loses nothing.
 */
public final class BossStats implements Listener {

    /** One place on a leaderboard. */
    public record Top(@NotNull UUID player, @NotNull String name, double value) {}

    /** Runs things away from the server's threads. */
    public interface Background {
        void run(@NotNull Runnable task);

        void later(@NotNull Runnable task, int seconds);
    }

    private static final int RETRY_SECONDS = 60;
    /** If the database is gone for so long that this many fights wait, the oldest are dropped. */
    private static final int MOST_WAITING = 5000;

    private final DatabaseSettings settings;
    private final Path folder;
    private final Logger log;
    private final Background background;
    private final Predicate<UUID> online;
    private final List<String> bossIds;

    /** Guards the memory below it for short moments. The database is never used while holding it. */
    private final Object memory = new Object();
    private final Map<UUID, Map<String, PlayerStats>> players = new ConcurrentHashMap<>();
    private final Map<String, BossTotals> totals = new ConcurrentHashMap<>();
    private List<StatsDatabase.Change> unsaved = new ArrayList<>();
    private final Set<UUID> toLoad = new HashSet<>();
    private final Set<String> outdated = new HashSet<>();

    private final Map<String, List<Top>> tops = new ConcurrentHashMap<>();

    /** Only one task uses the database at a time. */
    private final Object work = new Object();
    private @Nullable StatsDatabase database;
    private boolean failing;
    private boolean retrying;
    private boolean totalsLoaded;
    private final AtomicBoolean waiting = new AtomicBoolean();
    private volatile boolean stopped;

    public BossStats(@NotNull DatabaseSettings settings, @NotNull Collection<String> bossIds, @NotNull Path folder, @NotNull Logger log,
                     @NotNull Background background, @NotNull Predicate<UUID> online) {
        this.settings = settings;
        this.bossIds = List.copyOf(bossIds);
        this.folder = folder;
        this.log = log;
        this.background = background;
        this.online = online;
    }

    /** Connects, and reads the leaderboards and everyone who's already online. */
    public void start(@NotNull Collection<UUID> onlineNow) {
        if (!settings.enabled) return;
        synchronized (memory) {
            toLoad.addAll(onlineNow);
            outdateAll();
        }
        wake();
        // Other servers only share a MySQL database.
        if (settings.refreshMinutes > 0 && settings.type.trim().toLowerCase(Locale.ROOT).matches("mysql|mariadb")) refreshLater();
    }

    private void refreshLater() {
        background.later(() -> {
            if (stopped) return;
            synchronized (memory) {
                outdateAll();
            }
            wake();
            refreshLater();
        }, settings.refreshMinutes * 60);
    }

    private void outdateAll() {
        outdated.addAll(bossIds);
        outdated.add(StatsDatabase.ALL);
    }

    /** Saves what's left and disconnects. Waits for the database, so only while the server stops. */
    public void stop() {
        stopped = true;
        synchronized (work) {
            boolean left;
            synchronized (memory) {
                left = !unsaved.isEmpty();
                toLoad.clear();
                outdated.clear();
            }
            if (left) {
                try {
                    save(open());
                } catch (SQLException | RuntimeException ex) {
                    log.warning("Boss stats of the last " + unsaved.size() + " changes couldn't be saved: " + ex.getMessage());
                }
            }
            if (database != null) database.close();
            database = null;
        }
    }

    // ---- Changes ----

    /**
     * A fight is over.
     *
     * @param killed  the boss died
     * @param escaped the time ran out. If neither, an admin or the server ended it, and only the spawn counts.
     * @param ranked  everyone who did damage, best first
     */
    public void fightEnded(@NotNull String boss, boolean killed, boolean escaped, @NotNull List<Ranked> ranked) {
        List<StatsDatabase.PlayerChange> changes = new ArrayList<>();
        double damage = 0;
        if (killed || escaped) {
            for (int place = 0; place < ranked.size(); place++) {
                Ranked each = ranked.get(place);
                damage += each.damage();
                changes.add(new StatsDatabase.PlayerChange(each.id(), each.name(), boss, new PlayerStats(1, killed ? 1 : 0,
                        killed && place == 0 ? 1 : 0, 0, each.damage(), each.damage())));
            }
        }
        add(new StatsDatabase.Change(boss, new BossTotals(1, killed ? 1 : 0, escaped ? 1 : 0, damage), changes));
    }

    /** This player used a Summoning Eye. */
    public void summoned(@NotNull Player player, @NotNull String boss) {
        summoned(player.getUniqueId(), player.getName(), boss);
    }

    void summoned(@NotNull UUID player, @NotNull String name, @NotNull String boss) {
        add(new StatsDatabase.Change(boss, BossTotals.NONE, List.of(
                new StatsDatabase.PlayerChange(player, name, boss, new PlayerStats(0, 0, 0, 1, 0, 0)))));
    }

    private void add(@NotNull StatsDatabase.Change change) {
        if (!settings.enabled) return;
        synchronized (memory) {
            unsaved.add(change);
            if (unsaved.size() > MOST_WAITING) unsaved.removeFirst();
            for (StatsDatabase.PlayerChange each : change.players()) {
                Map<String, PlayerStats> known = players.get(each.player());
                if (known != null) apply(known, each);
            }
            if (!change.totals().equals(BossTotals.NONE)) {
                totals.merge(change.boss(), change.totals(), BossTotals::plus);
                totals.merge(StatsDatabase.ALL, change.totals(), BossTotals::plus);
            }
            if (!change.players().isEmpty()) {
                outdated.add(change.boss());
                outdated.add(StatsDatabase.ALL);
            }
        }
        wake();
    }

    private static void apply(@NotNull Map<String, PlayerStats> known, @NotNull StatsDatabase.PlayerChange change) {
        known.merge(change.boss(), change.add(), PlayerStats::plus);
        known.merge(StatsDatabase.ALL, change.add(), PlayerStats::plus);
    }

    // ---- The database ----

    /** Has the background task run soon. Many calls at once still make it run only once. */
    private void wake() {
        if (!stopped && !waiting.getAndSet(true)) background.run(this::runWork);
    }

    private void runWork() {
        synchronized (work) {
            waiting.set(false); // anything new from here on needs another run
            if (stopped) return;
            try {
                StatsDatabase open = open();
                save(open);
                load(open);
                if (failing) log.info("The boss stats database works again.");
                failing = false;
            } catch (SQLException | RuntimeException ex) {
                if (!failing) {
                    log.warning("The boss stats database can't be used right now: " + ex.getMessage()
                            + " - nothing is lost, it's tried again every minute.");
                }
                failing = true;
                if (retrying) return; // one retry at a time, however many players join meanwhile
                retrying = true;
                background.later(() -> {
                    synchronized (work) {
                        retrying = false;
                    }
                    wake();
                }, RETRY_SECONDS);
            }
        }
    }

    private @NotNull StatsDatabase open() throws SQLException {
        if (database == null) database = new StatsDatabase(settings, folder);
        return database;
    }

    private void save(@NotNull StatsDatabase open) throws SQLException {
        List<StatsDatabase.Change> batch;
        synchronized (memory) {
            if (unsaved.isEmpty()) return;
            batch = unsaved;
            unsaved = new ArrayList<>();
        }
        try {
            open.save(batch);
        } catch (SQLException | RuntimeException ex) {
            synchronized (memory) {
                batch.addAll(unsaved);
                unsaved = batch;
            }
            throw ex;
        }
    }

    private void load(@NotNull StatsDatabase open) throws SQLException {
        Set<UUID> wanted;
        Set<String> bosses;
        synchronized (memory) {
            wanted = Set.copyOf(toLoad);
            bosses = Set.copyOf(outdated);
        }
        // Everything saved so far is in what's read here. What was added since is still in the queue, so it goes on top.
        Map<UUID, Map<String, PlayerStats>> read = wanted.isEmpty() ? Map.of() : open.players(wanted);
        Map<String, BossTotals> allTotals = !totalsLoaded || bosses.size() > bossIds.size() ? open.totals() : null;
        synchronized (memory) {
            read.forEach((id, stats) -> {
                if (!toLoad.remove(id) || !online.test(id)) return; // left already
                Map<String, PlayerStats> now = new ConcurrentHashMap<>(stats);
                for (StatsDatabase.Change change : unsaved) {
                    for (StatsDatabase.PlayerChange each : change.players()) {
                        if (each.player().equals(id)) apply(now, each);
                    }
                }
                players.put(id, now);
            });
            if (allTotals != null) {
                Map<String, BossTotals> now = new HashMap<>(allTotals);
                for (StatsDatabase.Change change : unsaved) {
                    now.merge(change.boss(), change.totals(), BossTotals::plus);
                    now.merge(StatsDatabase.ALL, change.totals(), BossTotals::plus);
                }
                totals.putAll(now);
                totalsLoaded = true;
            }
        }
        if (bosses.isEmpty()) return;
        tops.putAll(open.tops(bosses, Math.clamp(settings.leaderboardSize, 1, 100)));
        synchronized (memory) {
            // Something new for the same boss is still in the queue, and that has its own run coming.
            outdated.removeAll(bosses);
            for (StatsDatabase.Change change : unsaved) {
                if (!change.players().isEmpty()) outdated.addAll(List.of(change.boss(), StatsDatabase.ALL));
            }
        }
    }

    // ---- Reading ----

    /** @param boss a boss id, or null for all bosses together. Zeros for a player who's offline. */
    public @NotNull PlayerStats player(@NotNull UUID player, @Nullable String boss) {
        Map<String, PlayerStats> known = players.get(player);
        return known == null ? PlayerStats.NONE : known.getOrDefault(boss == null ? StatsDatabase.ALL : boss, PlayerStats.NONE);
    }

    public @NotNull BossTotals totals(@Nullable String boss) {
        return totals.getOrDefault(boss == null ? StatsDatabase.ALL : boss, BossTotals.NONE);
    }

    /** Best first. Empty for a stat without a leaderboard. */
    public @NotNull List<Top> top(@Nullable String boss, @NotNull Stat stat) {
        return tops.getOrDefault(key(boss == null ? StatsDatabase.ALL : boss, stat), List.of());
    }

    static @NotNull String key(@NotNull String boss, @NotNull Stat stat) {
        return boss + ':' + stat.name();
    }

    // ---- Players ----

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        joined(event.getPlayer().getUniqueId());
    }

    void joined(@NotNull UUID player) {
        if (!settings.enabled) return;
        synchronized (memory) {
            toLoad.add(player);
        }
        wake();
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        left(event.getPlayer().getUniqueId());
    }

    void left(@NotNull UUID player) {
        synchronized (memory) {
            toLoad.remove(player);
            players.remove(player);
        }
    }

    /** For the plugin: who's online, any thread. */
    public static boolean isOnline(@NotNull UUID player) {
        return Bukkit.getPlayer(player) != null;
    }
}
