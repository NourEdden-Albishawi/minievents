package net.playjfg.koth.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * All KOTH settings, read once from config.yml.
 * It never changes after loading. A reload just makes a new one and swaps it in,
 * so a running event never sees half-old, half-new settings.
 */
public record KothConfig(
        // schedule
        boolean scheduleEnabled,
        int everyHours,
        int minPlayers,
        // game
        int captureSeconds,
        int maxMinutes,
        int barRadius,
        // zone
        @NotNull String zoneName,
        @NotNull String world,
        @NotNull BoundingBox box,
        // rewards (index 0 = 1st place, 1 = 2nd, 2 = 3rd)
        @NotNull List<List<String>> rewards,
        // messages
        @NotNull Messages messages
) {

    /** Every message text, still raw MiniMessage. An empty one means "don't send". */
    public record Messages(
            @NotNull String start,
            @NotNull String newHolder,
            @NotNull String captured,
            @NotNull String timeout,
            @NotNull String noWinners,
            @NotNull String winnerLine,
            @NotNull String bar,
            @NotNull String barEmpty
    ) {}

    public static @NotNull KothConfig load(@NotNull FileConfiguration file) {
        // Keep every number sane, so a typo in the config can't break the game.
        int captureSeconds = Math.max(1, file.getInt("game.capture-seconds", 180));
        int maxMinutes = Math.max(1, file.getInt("game.max-minutes", 15));

        return new KothConfig(
                file.getBoolean("schedule.enabled", true),
                Math.max(1, file.getInt("schedule.every-hours", 4)),
                Math.max(0, file.getInt("schedule.min-players", 10)),
                captureSeconds,
                maxMinutes,
                Math.max(0, file.getInt("game.bar-radius", 64)),
                file.getString("zone.name", "Hill"),
                file.getString("zone.world", "world"),
                readBox(file.getString("zone.pos1", "0,64,0"), file.getString("zone.pos2", "10,74,10")),
                List.of(
                        file.getStringList("rewards.first"),
                        file.getStringList("rewards.second"),
                        file.getStringList("rewards.third")
                ),
                readMessages(file.getConfigurationSection("messages"))
        );
    }

    /** How long the event may run, in seconds. */
    public int maxSeconds() {
        return maxMinutes * 60;
    }

    /** Turns two "x,y,z" corners into a box that covers both corner blocks fully. */
    private static @NotNull BoundingBox readBox(@NotNull String pos1, @NotNull String pos2) {
        int[] a = readBlock(pos1);
        int[] b = readBlock(pos2);
        // +1 on the max side, because a block at x=10 reaches to 11.
        return new BoundingBox(
                Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]) + 1, Math.max(a[1], b[1]) + 1, Math.max(a[2], b[2]) + 1
        );
    }

    private static int[] readBlock(@NotNull String raw) {
        String[] parts = raw.split(",");
        if (parts.length != 3) throw new IllegalArgumentException("Zone position must look like \"x,y,z\", got: " + raw);
        return new int[]{
                Integer.parseInt(parts[0].trim()),
                Integer.parseInt(parts[1].trim()),
                Integer.parseInt(parts[2].trim())
        };
    }

    private static @NotNull Messages readMessages(ConfigurationSection section) {
        // A missing section just means every message is empty (turned off).
        if (section == null) return new Messages("", "", "", "", "", "", "", "");
        return new Messages(
                section.getString("start", ""),
                section.getString("new-holder", ""),
                section.getString("captured", ""),
                section.getString("timeout", ""),
                section.getString("no-winners", ""),
                section.getString("winner-line", ""),
                section.getString("bar", ""),
                section.getString("bar-empty", "")
        );
    }
}
