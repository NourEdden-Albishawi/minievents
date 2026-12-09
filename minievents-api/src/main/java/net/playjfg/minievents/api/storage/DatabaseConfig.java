package net.playjfg.minievents.api.storage;

import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.annotation.Comment;

public final class DatabaseConfig extends OkaeriConfig {

    @Comment("MySQL Database Settings (Permanent Storage)")
    public String mysqlHost = "127.0.0.1";
    public int mysqlPort = 3306;
    public String mysqlDatabase = "minievents";
    public String mysqlUsername = "root";
    public String mysqlPassword = "password";
    public int mysqlPoolSize = 10;
    public boolean mysqlUseSsl = false;

    @Comment("Redis Cache Settings (Fast In-Memory Cache & Leaderboards)")
    public boolean redisEnabled = true;
    public String redisHost = "127.0.0.1";
    public int redisPort = 6379;
    public String redisPassword = "";
    public int redisDatabase = 0;
    public int redisCacheTtlSeconds = 21600; // 6 hours
}
