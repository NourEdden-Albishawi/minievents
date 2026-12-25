package net.playjfg.bosses.stats;

import net.playjfg.bosses.config.DatabaseSettings;
import net.playjfg.minievents.libs.hikari.HikariConfig;
import net.playjfg.minievents.libs.hikari.HikariDataSource;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The stats tables. One row per player and boss, plus one per player with {@link #ALL} as the boss, so every leaderboard
 * is a plain read of an index. All of this waits for the database: never call it on a server thread.
 */
final class StatsDatabase implements AutoCloseable {

    /** The boss id of the rows that count every boss together. */
    static final String ALL = "all";
    /** Players read with one query. SQLite and MySQL both allow more. */
    private static final int PLAYERS_PER_QUERY = 100;

    /** Numbers to add to a player's rows. */
    record PlayerChange(@NotNull UUID player, @NotNull String name, @NotNull String boss, @NotNull PlayerStats add) {}

    /** Everything one fight, or one used Summoning Eye, changes. Saved completely or not at all. */
    record Change(@NotNull String boss, @NotNull BossTotals totals, @NotNull List<PlayerChange> players) {}

    private final HikariDataSource pool;
    private final boolean sqlite;
    private final String playerTable;
    private final String totalsTable;

    /** Connects and makes the tables if they're missing. */
    StatsDatabase(@NotNull DatabaseSettings settings, @NotNull Path folder) throws SQLException {
        this.sqlite = !settings.type.trim().equalsIgnoreCase("mysql") && !settings.type.trim().equalsIgnoreCase("mariadb");
        String prefix = settings.tablePrefix.replaceAll("[^A-Za-z0-9_]", "");
        this.playerTable = prefix + "player_stats";
        this.totalsTable = prefix + "totals";

        HikariConfig config = new HikariConfig();
        config.setPoolName("MiniEventsBosses");
        config.setConnectionTimeout(5000);
        if (sqlite) {
            config.setDriverClassName("org.sqlite.JDBC");
            config.setJdbcUrl("jdbc:sqlite:" + folder.resolve("stats.db").toAbsolutePath());
            config.setMaximumPoolSize(1); // it only lets one write at a time anyway
        } else {
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            config.setJdbcUrl("jdbc:mysql://" + settings.host + ":" + settings.port + "/" + settings.database
                    + "?sslMode=" + (settings.ssl ? "REQUIRED" : "PREFERRED") + "&allowPublicKeyRetrieval=true&characterEncoding=utf8");
            config.setUsername(settings.username);
            config.setPassword(settings.password);
            config.setMaximumPoolSize(Math.clamp(settings.poolSize, 1, 20));
            config.setMinimumIdle(1);
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("rewriteBatchedStatements", "true"); // one message for a whole fight
        }
        try {
            this.pool = new HikariDataSource(config);
        } catch (RuntimeException ex) { // no driver, wrong password, not reachable...
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new SQLException(cause.getMessage(), ex);
        }
        try {
            createTables();
        } catch (SQLException ex) {
            pool.close();
            throw ex;
        }
    }

    private void createTables() throws SQLException {
        List<String> indexes = new ArrayList<>();
        StringBuilder inline = new StringBuilder();
        for (Stat stat : Stat.values()) {
            if (!stat.ranked) continue;
            String name = playerTable + "_" + stat.column;
            indexes.add("CREATE INDEX IF NOT EXISTS " + name + " ON " + playerTable + " (boss_id, " + stat.column + ")");
            inline.append(", INDEX ").append(name).append(" (boss_id, ").append(stat.column).append(")");
        }
        try (Connection connection = pool.getConnection(); Statement statement = connection.createStatement()) {
            if (sqlite) statement.execute("PRAGMA journal_mode=WAL"); // far fewer waits for the disk
            statement.execute("CREATE TABLE IF NOT EXISTS " + playerTable + " (player_uuid CHAR(36) NOT NULL, boss_id VARCHAR(32) NOT NULL, "
                    + "player_name VARCHAR(32) NOT NULL, fights BIGINT NOT NULL, kills BIGINT NOT NULL, wins BIGINT NOT NULL, "
                    + "summoned BIGINT NOT NULL, total_damage DOUBLE NOT NULL, best_damage DOUBLE NOT NULL, "
                    + "PRIMARY KEY (player_uuid, boss_id)" + (sqlite ? "" : inline) + ")");
            statement.execute("CREATE TABLE IF NOT EXISTS " + totalsTable + " (boss_id VARCHAR(32) NOT NULL PRIMARY KEY, "
                    + "spawned BIGINT NOT NULL, killed BIGINT NOT NULL, escaped BIGINT NOT NULL, total_damage DOUBLE NOT NULL)");
            if (sqlite) { // MySQL has no "if not exists" for these, so there they're part of the table
                for (String index : indexes) statement.execute(index);
            }
        }
    }

    /** An insert that adds to the row if there already is one. The database does the adding, so several servers can share it. */
    private @NotNull String upsert(@NotNull String table, @NotNull List<String> keys, @NotNull List<String> replaced, @NotNull List<String> added,
                                   @NotNull List<String> highest) {
        List<String> columns = new ArrayList<>(keys);
        columns.addAll(replaced);
        columns.addAll(added);
        columns.addAll(highest);
        List<String> updates = new ArrayList<>();
        for (String column : replaced) updates.add(column + " = " + incoming(column));
        for (String column : added) updates.add(column + " = " + table + "." + column + " + " + incoming(column));
        for (String column : highest) {
            updates.add(column + " = " + (sqlite ? "MAX(" : "GREATEST(") + table + "." + column + ", " + incoming(column) + ")");
        }
        return "INSERT INTO " + table + " (" + String.join(", ", columns) + ") VALUES (?" + ", ?".repeat(columns.size() - 1) + ") "
                + (sqlite ? "ON CONFLICT (" + String.join(", ", keys) + ") DO UPDATE SET " : "ON DUPLICATE KEY UPDATE ")
                + String.join(", ", updates);
    }

    private @NotNull String incoming(@NotNull String column) {
        return sqlite ? "excluded." + column : "VALUES(" + column + ")";
    }

    /** Saves everything in one transaction. If it throws, nothing was saved. */
    void save(@NotNull Collection<Change> changes) throws SQLException {
        String players = upsert(playerTable, List.of("player_uuid", "boss_id"), List.of("player_name"),
                List.of("fights", "kills", "wins", "summoned", "total_damage"), List.of("best_damage"));
        String totals = upsert(totalsTable, List.of("boss_id"), List.of(), List.of("spawned", "killed", "escaped", "total_damage"), List.of());
        try (Connection connection = pool.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement player = connection.prepareStatement(players); PreparedStatement total = connection.prepareStatement(totals)) {
                boolean anyPlayer = false, anyTotal = false;
                for (Change change : changes) {
                    for (PlayerChange each : change.players()) {
                        add(player, each, each.boss());
                        add(player, each, ALL);
                        anyPlayer = true;
                    }
                    if (change.totals().equals(BossTotals.NONE)) continue;
                    add(total, change.totals(), change.boss());
                    add(total, change.totals(), ALL);
                    anyTotal = true;
                }
                if (anyPlayer) player.executeBatch();
                if (anyTotal) total.executeBatch();
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        } // the pool switches auto-commit back on
    }

    private static void add(@NotNull PreparedStatement statement, @NotNull PlayerChange change, @NotNull String boss) throws SQLException {
        PlayerStats stats = change.add();
        statement.setString(1, change.player().toString());
        statement.setString(2, boss);
        statement.setString(3, change.name().length() > 32 ? change.name().substring(0, 32) : change.name());
        statement.setLong(4, stats.fights());
        statement.setLong(5, stats.kills());
        statement.setLong(6, stats.wins());
        statement.setLong(7, stats.summoned());
        statement.setDouble(8, stats.damage());
        statement.setDouble(9, stats.best());
        statement.addBatch();
    }

    private static void add(@NotNull PreparedStatement statement, @NotNull BossTotals totals, @NotNull String boss) throws SQLException {
        statement.setString(1, boss);
        statement.setLong(2, totals.spawned());
        statement.setLong(3, totals.killed());
        statement.setLong(4, totals.escaped());
        statement.setDouble(5, totals.damage());
        statement.addBatch();
    }

    /** Their numbers by boss id. Players who never fought get an empty map. */
    @NotNull Map<UUID, Map<String, PlayerStats>> players(@NotNull Collection<UUID> ids) throws SQLException {
        Map<UUID, Map<String, PlayerStats>> found = new HashMap<>();
        for (UUID id : ids) found.put(id, new HashMap<>());
        Iterator<UUID> left = found.keySet().stream().toList().iterator();
        try (Connection connection = pool.getConnection()) {
            while (left.hasNext()) {
                List<UUID> some = new ArrayList<>();
                while (left.hasNext() && some.size() < PLAYERS_PER_QUERY) some.add(left.next());
                try (PreparedStatement statement = connection.prepareStatement("SELECT player_uuid, boss_id, fights, kills, wins, summoned, "
                        + "total_damage, best_damage FROM " + playerTable + " WHERE player_uuid IN (?" + ", ?".repeat(some.size() - 1) + ")")) {
                    for (int i = 0; i < some.size(); i++) statement.setString(i + 1, some.get(i).toString());
                    try (ResultSet rows = statement.executeQuery()) {
                        while (rows.next()) {
                            found.get(UUID.fromString(rows.getString(1))).put(rows.getString(2), new PlayerStats(rows.getLong(3),
                                    rows.getLong(4), rows.getLong(5), rows.getLong(6), rows.getDouble(7), rows.getDouble(8)));
                        }
                    }
                }
            }
        }
        return found;
    }

    @NotNull Map<String, BossTotals> totals() throws SQLException {
        Map<String, BossTotals> totals = new HashMap<>();
        try (Connection connection = pool.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT boss_id, spawned, killed, escaped, total_damage FROM " + totalsTable)) {
            while (rows.next()) {
                totals.put(rows.getString(1), new BossTotals(rows.getLong(2), rows.getLong(3), rows.getLong(4), rows.getDouble(5)));
            }
        }
        return totals;
    }

    /** The best players of each of these bosses, for every stat with a leaderboard. */
    @NotNull Map<String, List<BossStats.Top>> tops(@NotNull Collection<String> bosses, int size) throws SQLException {
        Map<String, List<BossStats.Top>> tops = new HashMap<>();
        try (Connection connection = pool.getConnection()) {
            for (Stat stat : Stat.values()) {
                if (!stat.ranked) continue;
                try (PreparedStatement statement = connection.prepareStatement(String.format(Locale.ROOT,
                        "SELECT player_uuid, player_name, %1$s FROM %2$s WHERE boss_id = ? AND %1$s > 0 ORDER BY %1$s DESC LIMIT ?", stat.column, playerTable))) {
                    for (String boss : bosses) {
                        statement.setString(1, boss);
                        statement.setInt(2, size);
                        List<BossStats.Top> top = new ArrayList<>();
                        try (ResultSet rows = statement.executeQuery()) {
                            while (rows.next()) top.add(new BossStats.Top(UUID.fromString(rows.getString(1)), rows.getString(2), rows.getDouble(3)));
                        }
                        tops.put(BossStats.key(boss, stat), List.copyOf(top));
                    }
                }
            }
        }
        return tops;
    }

    @Override
    public void close() {
        pool.close();
    }
}
