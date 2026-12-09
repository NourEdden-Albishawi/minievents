package net.playjfg.minievents.api.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class StorageManager {

    private final Plugin plugin;
    private final DatabaseConfig config;
    private HikariDataSource dataSource;
    private JedisPool jedisPool;

    public StorageManager(@NotNull Plugin plugin, @NotNull DatabaseConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void init() {
        // 1. Initialize MySQL (HikariCP)
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("MiniEvents-MySQL");
        hikari.setJdbcUrl("jdbc:mysql://" + config.mysqlHost + ":" + config.mysqlPort + "/" + config.mysqlDatabase
                + "?useSSL=" + config.mysqlUseSsl + "&allowPublicKeyRetrieval=true&characterEncoding=utf8");
        hikari.setUsername(config.mysqlUsername);
        hikari.setPassword(config.mysqlPassword);
        hikari.setMaximumPoolSize(config.mysqlPoolSize);
        hikari.setMinimumIdle(2);
        hikari.setConnectionTimeout(5000L);
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        hikari.addDataSourceProperty("useServerPrepStmts", "true");

        this.dataSource = new HikariDataSource(hikari);
        createTables();
        plugin.getLogger().info("Connected to MySQL via HikariCP.");

        // 2. Initialize Redis (JedisPool)
        if (config.redisEnabled) {
            JedisPoolConfig poolConfig = new JedisPoolConfig();
            poolConfig.setMaxTotal(16);
            poolConfig.setMaxIdle(8);
            poolConfig.setMinIdle(2);

            if (config.redisPassword != null && !config.redisPassword.isEmpty()) {
                this.jedisPool = new JedisPool(poolConfig, config.redisHost, config.redisPort, 2000, config.redisPassword, config.redisDatabase);
            } else {
                this.jedisPool = new JedisPool(poolConfig, config.redisHost, config.redisPort, 2000, null, config.redisDatabase);
            }
            plugin.getLogger().info("Connected to Redis cache at " + config.redisHost + ":" + config.redisPort);
        }
    }

    private void createTables() {
        String alertsTable = """
                CREATE TABLE IF NOT EXISTS minievents_alerts (
                    player_uuid CHAR(36) NOT NULL,
                    event_type VARCHAR(32) NOT NULL,
                    PRIMARY KEY (player_uuid, event_type)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """;

        String statsTable = """
                CREATE TABLE IF NOT EXISTS minievents_stats (
                    player_uuid CHAR(36) NOT NULL,
                    event_type VARCHAR(32) NOT NULL,
                    stat_key VARCHAR(32) NOT NULL,
                    stat_value BIGINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (player_uuid, event_type, stat_key),
                    INDEX idx_leaderboard (event_type, stat_key, stat_value DESC)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """;

        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(alertsTable);
            stmt.execute(statsTable);
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to create database tables: " + e.getMessage());
        }
    }

    public @NotNull Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    public boolean isRedisEnabled() {
        return jedisPool != null && !jedisPool.isClosed();
    }

    public @Nullable Jedis getJedis() {
        return isRedisEnabled() ? jedisPool.getResource() : null;
    }

    public int getCacheTtl() {
        return config.redisCacheTtlSeconds;
    }

    public void shutdown() {
        if (jedisPool != null && !jedisPool.isClosed()) jedisPool.close();
        if (dataSource != null && !dataSource.isClosed()) dataSource.close();
    }
}
