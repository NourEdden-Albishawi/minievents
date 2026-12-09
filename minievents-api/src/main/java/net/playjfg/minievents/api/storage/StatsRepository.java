package net.playjfg.minievents.api.storage;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.resps.Tuple;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class StatsRepository implements Listener {

    private final Plugin plugin;
    private final StorageManager storage;
    private final Map<UUID, Object2LongOpenHashMap<String>> localCache = new ConcurrentHashMap<>();

    public StatsRepository(@NotNull Plugin plugin, @NotNull StorageManager storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public long getCachedStat(@NotNull UUID playerId, @NotNull String eventType, @NotNull String statKey) {
        Object2LongOpenHashMap<String> map = localCache.get(playerId);
        if (map == null) return 0L;
        synchronized (map) {
            return map.getLong(buildKey(eventType, statKey));
        }
    }

    public void incrementStat(@NotNull UUID playerId, @NotNull String eventType, @NotNull String statKey, long delta) {
        String type = eventType.toLowerCase(Locale.ROOT);
        String key = statKey.toLowerCase(Locale.ROOT);
        String field = type + ":" + key;

        Object2LongOpenHashMap<String> map = localCache.computeIfAbsent(playerId, k -> new Object2LongOpenHashMap<>());
        long newTotal;
        synchronized (map) {
            newTotal = map.addTo(field, delta) + delta;
        }

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            if (storage.isRedisEnabled()) {
                String redisHash = "minievents:stats:" + playerId;
                String redisLeaderboard = "minievents:lb:" + field;
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null) {
                        long updated = jedis.hincrBy(redisHash, field, delta);
                        jedis.expire(redisHash, storage.getCacheTtl());
                        jedis.zadd(redisLeaderboard, updated, playerId.toString());
                    }
                }
            }

            String sql = """
                    INSERT INTO minievents_stats (player_uuid, event_type, stat_key, stat_value)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE stat_value = stat_value + VALUES(stat_value);
                    """;
            try (Connection conn = storage.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                ps.setString(2, type);
                ps.setString(3, key);
                ps.setLong(4, delta);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to increment stat in MySQL: " + e.getMessage());
            }
        });
    }

    public @NotNull CompletableFuture<List<LeaderboardEntry>> getTop(@NotNull String eventType, @NotNull String statKey, int limit) {
        CompletableFuture<List<LeaderboardEntry>> future = new CompletableFuture<>();
        String type = eventType.toLowerCase(Locale.ROOT);
        String key = statKey.toLowerCase(Locale.ROOT);

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            if (storage.isRedisEnabled()) {
                String redisLeaderboard = "minievents:lb:" + type + ":" + key;
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null && jedis.exists(redisLeaderboard)) {
                        List<Tuple> tuples = jedis.zrevrangeWithScores(redisLeaderboard, 0, limit - 1);
                        List<LeaderboardEntry> entries = new ArrayList<>(tuples.size());
                        for (Tuple t : tuples) {
                            entries.add(new LeaderboardEntry(UUID.fromString(t.getElement()), (long) t.getScore()));
                        }
                        future.complete(entries);
                        return;
                    }
                }
            }

            List<LeaderboardEntry> results = new ArrayList<>(limit);
            String sql = """
                    SELECT player_uuid, stat_value FROM minievents_stats
                    WHERE event_type = ? AND stat_key = ?
                    ORDER BY stat_value DESC LIMIT ?;
                    """;
            try (Connection conn = storage.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, type);
                ps.setString(2, key);
                ps.setInt(3, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        results.add(new LeaderboardEntry(
                                UUID.fromString(rs.getString("player_uuid")),
                                rs.getLong("stat_value")
                        ));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to fetch leaderboard: " + e.getMessage());
            }
            future.complete(results);
        });

        return future;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String redisHash = "minievents:stats:" + uuid;

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            if (storage.isRedisEnabled()) {
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null && jedis.exists(redisHash)) {
                        Map<String, String> cached = jedis.hgetAll(redisHash);
                        Object2LongOpenHashMap<String> map = new Object2LongOpenHashMap<>();
                        cached.forEach((k, v) -> {
                            if (!k.equals("_empty")) map.put(k, Long.parseLong(v));
                        });
                        if (!map.isEmpty()) localCache.put(uuid, map);
                        return;
                    }
                }
            }

            Object2LongOpenHashMap<String> loaded = new Object2LongOpenHashMap<>();
            Map<String, String> forRedis = new HashMap<>();
            String sql = "SELECT event_type, stat_key, stat_value FROM minievents_stats WHERE player_uuid = ?;";

            try (Connection conn = storage.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String field = buildKey(rs.getString("event_type"), rs.getString("stat_key"));
                        long val = rs.getLong("stat_value");
                        loaded.put(field, val);
                        forRedis.put(field, String.valueOf(val));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to load stats for " + uuid + ": " + e.getMessage());
            }

            if (!loaded.isEmpty()) {
                localCache.put(uuid, loaded);
            }

            if (storage.isRedisEnabled()) {
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null) {
                        if (forRedis.isEmpty()) {
                            jedis.hset(redisHash, "_empty", "1");
                        } else {
                            jedis.hset(redisHash, forRedis);
                        }
                        jedis.expire(redisHash, storage.getCacheTtl());
                    }
                }
            }
        });
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        localCache.remove(event.getPlayer().getUniqueId());
    }

    private static @NotNull String buildKey(@NotNull String type, @NotNull String key) {
        return type.toLowerCase(Locale.ROOT) + ":" + key.toLowerCase(Locale.ROOT);
    }

    public record LeaderboardEntry(@NotNull UUID playerId, long value) {}
}
