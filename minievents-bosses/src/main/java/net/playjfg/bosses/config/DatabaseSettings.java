package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;

/** The database section of config.yml. */
public class DatabaseSettings extends OkaeriConfig {

    @Comment("false = no stats are kept, and their placeholders show 0")
    public boolean enabled = true;

    @Comment({"sqlite: a file in this folder (stats.db). Nothing to set up, best for one server.",
            "mysql: your MySQL or MariaDB server, so several servers can share the same stats. Fill in the settings below."})
    public String type = "sqlite";

    public String host = "127.0.0.1";
    public int port = 3306;
    public String database = "minievents";
    public String username = "root";
    public String password = "";
    public boolean ssl = false;

    @CustomKey("pool-size")
    @Comment("HikariCP connections kept open. The plugin rarely needs more than one at a time. SQLite always uses 1.")
    public int poolSize = 3;

    @CustomKey("table-prefix")
    @Comment("letters, digits and _ only")
    public String tablePrefix = "bosses_";

    @CustomKey("leaderboard-size")
    @Comment("how many places the %bosses_top_...% placeholders have")
    public int leaderboardSize = 10;

    @CustomKey("refresh-minutes")
    @Comment("Leaderboards are read again after every fight, and this often in between (for other servers on the same database). 0 = only after fights.")
    public int refreshMinutes = 5;
}
