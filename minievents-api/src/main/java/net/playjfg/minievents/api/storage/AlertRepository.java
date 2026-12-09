package net.playjfg.minievents.api.storage;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import redis.clients.jedis.Jedis;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AlertRepository implements Listener {

    private final Plugin plugin;
    private final StorageManager storage;
    private final Map<UUID, Set<String>> localCache = new ConcurrentHashMap<>();

    public AlertRepository(@NotNull Plugin plugin, @NotNull StorageManager storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public boolean hasAlertsEnabled(@NotNull UUID playerId, @NotNull String eventType) {
        Set<String> muted = localCache.get(playerId);
        if (muted == null || muted.isEmpty()) return true;
        return !muted.contains("all") && !muted.contains(eventType.toLowerCase(Locale.ROOT));
    }

    public boolean toggleAlert(@NotNull UUID playerId, @NotNull String eventType) {
        String key = eventType.toLowerCase(Locale.ROOT);
        Set<String> muted = localCache.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet());

        boolean nowEnabled;
        if (muted.remove(key)) {
            if (muted.isEmpty()) localCache.remove(playerId);
            nowEnabled = true;
        } else {
            muted.add(key);
            nowEnabled = false;
        }

        boolean shouldMute = !nowEnabled;
        Bukkit.getAsyncScheduler().runNow(plugin, task -> persistToggle(playerId, key, shouldMute));
        return nowEnabled;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String redisKey = "minievents:alerts:" + uuid;

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            if (storage.isRedisEnabled()) {
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null && jedis.exists(redisKey)) {
                        Set<String> cached = jedis.smembers(redisKey);
                        cached.remove("_empty");
                        if (!cached.isEmpty()) {
                            Set<String> set = ConcurrentHashMap.newKeySet();
                            set.addAll(cached);
                            localCache.put(uuid, set);
                        }
                        return;
                    }
                }
            }

            Set<String> loaded = ConcurrentHashMap.newKeySet();
            String sql = "SELECT event_type FROM minievents_alerts WHERE player_uuid = ?;";
            try (Connection conn = storage.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        loaded.add(rs.getString("event_type"));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to load alerts for " + uuid + ": " + e.getMessage());
            }

            if (!loaded.isEmpty()) {
                localCache.put(uuid, loaded);
            }

            if (storage.isRedisEnabled()) {
                try (Jedis jedis = storage.getJedis()) {
                    if (jedis != null) {
                        if (loaded.isEmpty()) {
                            jedis.sadd(redisKey, "_empty");
                        } else {
                            jedis.sadd(redisKey, loaded.toArray(new String[0]));
                        }
                        jedis.expire(redisKey, storage.getCacheTtl());
                    }
                }
            }
        });
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        localCache.remove(event.getPlayer().getUniqueId());
    }

    private void persistToggle(@NotNull UUID uuid, @NotNull String eventType, boolean mute) {
        if (storage.isRedisEnabled()) {
            String redisKey = "minievents:alerts:" + uuid;
            try (Jedis jedis = storage.getJedis()) {
                if (jedis != null) {
                    jedis.srem(redisKey, "_empty");
                    if (mute) {
                        jedis.sadd(redisKey, eventType);
                    } else {
                        jedis.srem(redisKey, eventType);
                    }
                    jedis.expire(redisKey, storage.getCacheTtl());
                }
            }
        }

        String sql = mute
                ? "INSERT IGNORE INTO minievents_alerts (player_uuid, event_type) VALUES (?, ?);"
                : "DELETE FROM minievents_alerts WHERE player_uuid = ? AND event_type = ?;";
        try (Connection conn = storage.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, eventType);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to persist alert toggle: " + e.getMessage());
        }
    }
}
