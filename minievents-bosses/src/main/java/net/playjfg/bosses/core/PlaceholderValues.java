package net.playjfg.bosses.core;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.Texts;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.stats.BossStats;
import net.playjfg.bosses.stats.BossTotals;
import net.playjfg.bosses.stats.Stat;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Works out what a placeholder shows. Everything comes from memory, so any plugin can ask as often as it likes, from any
 * thread. All of these also work for one boss, with its id in front: kills of the Titan are titan_player_kills.
 *
 * <pre>
 * active status name name_plain id max_health arenas next next_seconds next_boss
 * health max percent left spawn world x y z damage rank fighters      the fight that's on
 * fight_top_1_name  fight_top_1_damage                                its best players
 * player_kills player_damage player_best player_wins player_fights player_summoned
 * total_spawned total_killed total_escaped total_damage
 * top_kills_1_name  top_kills_1_value   (kills, damage, best, wins)
 * place_kills                                                         the player's own place on that leaderboard
 * item_titans_heart                                                   an item's name
 * pack                                                                whether the player sees the 3D models
 * </pre>
 * Numbers can end in _formatted (12,345) or _short (12.3k).
 */
public final class PlaceholderValues {

    private static final LegacyComponentSerializer COLORED = LegacyComponentSerializer.builder().character('§').hexColors()
            .useUnusualXRepeatedCharacterHexFormat().build();

    private final Supplier<BossesConfig> config;
    private final BossRegistry bosses;
    private final BossStats stats;
    private final Predicate<Player> seesModels;
    /** Names are the same MiniMessage texts over and over. */
    private final Map<String, String> colored = new ConcurrentHashMap<>();

    public PlaceholderValues(@NotNull Supplier<BossesConfig> config, @NotNull BossRegistry bosses, @NotNull BossStats stats,
                             @NotNull Predicate<Player> seesModels) {
        this.config = config;
        this.bosses = bosses;
        this.stats = stats;
        this.seesModels = seesModels;
    }

    /**
     * @param only   the boss it's about, or null to find its id at the start of the key, or for all bosses
     * @param player who looks, or null
     * @return null if there's no such placeholder
     */
    public @Nullable String get(@Nullable BossModule only, @Nullable UUID player, @NotNull String key) {
        BossModule boss = only;
        if (boss == null) {
            for (BossModule each : bosses.all()) {
                if (key.length() > each.id().length() + 1 && key.startsWith(each.id()) && key.charAt(each.id().length()) == '_') {
                    boss = each;
                    key = key.substring(each.id().length() + 1);
                    break;
                }
            }
        }
        String id = boss == null ? null : boss.id();
        Texts.Placeholders texts = config.get().placeholders;

        int split = key.indexOf('_');
        String group = split < 0 ? key : key.substring(0, split), rest = split < 0 ? "" : key.substring(split + 1);
        switch (group) {
            case "player" -> {
                String[] name = unit(rest);
                Stat stat = Stat.fromId(name[0]);
                if (stat != null) return number(player == null ? 0 : stats.player(player, id).get(stat), name[1]);
            }
            case "total" -> {
                String[] name = unit(rest);
                BossTotals totals = stats.totals(id);
                switch (name[0]) {
                    case "spawned" -> { return number(totals.spawned(), name[1]); }
                    case "killed" -> { return number(totals.killed(), name[1]); }
                    case "escaped" -> { return number(totals.escaped(), name[1]); }
                    case "damage" -> { return number(totals.damage(), name[1]); }
                    default -> { }
                }
            }
            case "top" -> {
                String value = top(id, rest, texts);
                if (value != null) return value;
            }
            case "place" -> {
                Stat stat = Stat.fromId(rest);
                if (stat != null) return place(id, stat, player, texts);
            }
            case "item" -> {
                BossItemType type = BossItemType.fromId(rest);
                if (type != null) return colored(type.settings(config.get()).displayName);
            }
            default -> { }
        }

        BossFight fight = boss == null ? bosses.activeFight() : boss.activeFight();
        BossModule shown = boss != null || fight == null ? boss : bosses.get(fight.getTypeId());
        return switch (key) {
            case "active" -> fight == null ? texts.no : texts.yes;
            case "status" -> status(shown, fight, texts);
            case "id" -> shown == null ? texts.none : shown.id();
            case "name" -> shown == null ? texts.none : colored(shown.settings().boss().name);
            case "name_plain" -> shown == null ? texts.none
                    : PlainTextComponentSerializer.plainText().serialize(MessageService.parse(shown.settings().boss().name));
            case "max_health" -> shown == null ? texts.none : number(shown.maxHealth(), "");
            case "arenas" -> String.valueOf(arenas(boss));
            case "next" -> {
                BossModule next = next(boss);
                yield next == null ? texts.none : untilNext(next, texts);
            }
            case "next_seconds" -> {
                BossModule next = next(boss);
                yield next == null ? texts.none : String.valueOf(next.secondsUntilNext());
            }
            case "next_boss" -> {
                BossModule next = next(boss);
                yield next == null ? texts.none : colored(next.settings().boss().name);
            }
            case "pack" -> {
                Player online = player == null ? null : Bukkit.getPlayer(player);
                yield online != null && seesModels.test(online) ? texts.yes : texts.no;
            }
            default -> {
                if (key.startsWith("fight_top_")) yield fightTop(fight, key.substring("fight_top_".length()), texts);
                yield fight == null ? texts.none : fight.placeholder(key, player);
            }
        };
    }

    private static @NotNull String status(@Nullable BossModule boss, @Nullable BossFight fight, @NotNull Texts.Placeholders texts) {
        if (fight != null) return fight.isRising() ? texts.statusRising : texts.statusFighting;
        return boss != null && !boss.isEnabled() ? texts.statusOff : texts.statusWaiting;
    }

    private int arenas(@Nullable BossModule only) {
        int count = 0;
        for (BossModule boss : bosses.all()) {
            Map<String, BossesConfig.SpawnPoint> spawns = only == null || only == boss ? boss.settings().spawns() : null;
            if (spawns != null) count += spawns.size();
        }
        return count;
    }

    /** The boss whose turn comes first, or null if nothing is scheduled. */
    private @Nullable BossModule next(@Nullable BossModule only) {
        if (only != null) return only.secondsUntilNext() < 0 ? null : only;
        BossModule first = null;
        long soonest = Long.MAX_VALUE;
        for (BossModule boss : bosses.all()) {
            long seconds = boss.secondsUntilNext();
            if (seconds < 0 || seconds >= soonest) continue;
            first = boss;
            soonest = seconds;
        }
        return first;
    }

    /** The time until this boss is due, as configured in messages.yml. */
    public static @NotNull String untilNext(@NotNull BossModule boss, @NotNull Texts.Placeholders texts) {
        long seconds = boss.secondsUntilNext();
        if (seconds < 0) return texts.none;
        return seconds == 0 ? texts.now : time(seconds, texts.timeFormat);
    }

    static @NotNull String time(long seconds, @NotNull List<String> formats) {
        int format = seconds >= 86400 ? 0 : seconds >= 3600 ? 1 : 2;
        if (format >= formats.size()) return seconds + "s";
        return formats.get(format).replace("<d>", String.valueOf(seconds / 86400)).replace("<h>", String.valueOf(seconds / 3600 % 24))
                .replace("<m>", String.valueOf(seconds / 60 % 60)).replace("<s>", String.valueOf(seconds % 60));
    }

    /** {@code kills_1_name} or {@code kills_1_value}, with a unit if wanted. */
    private @Nullable String top(@Nullable String boss, @NotNull String key, @NotNull Texts.Placeholders texts) {
        String[] parts = key.split("_", 3);
        Stat stat = Stat.fromId(parts[0]);
        int place = parts.length < 3 ? 0 : wholeNumber(parts[1]);
        if (stat == null || place < 1) return null;
        List<BossStats.Top> top = stats.top(boss, stat);
        BossStats.Top there = place > top.size() ? null : top.get(place - 1);
        String[] what = unit(parts[2]);
        return switch (what[0]) {
            case "name" -> there == null ? texts.none : there.name();
            case "value" -> there == null ? texts.none : number(there.value(), what[1]);
            default -> null;
        };
    }

    private @NotNull String place(@Nullable String boss, @NotNull Stat stat, @Nullable UUID player, @NotNull Texts.Placeholders texts) {
        List<BossStats.Top> top = stats.top(boss, stat);
        for (int i = 0; i < top.size(); i++) {
            if (top.get(i).player().equals(player)) return String.valueOf(i + 1);
        }
        return texts.none;
    }

    /** {@code 1_name} or {@code 1_damage} of the fight that's on. */
    private static @Nullable String fightTop(@Nullable BossFight fight, @NotNull String key, @NotNull Texts.Placeholders texts) {
        String[] parts = key.split("_", 2);
        int place = wholeNumber(parts[0]);
        if (place < 1 || parts.length < 2) return null;
        List<BossRewardService.Ranked> best = fight == null ? List.of() : fight.best();
        BossRewardService.Ranked there = place > best.size() ? null : best.get(place - 1);
        String[] what = unit(parts[1]);
        return switch (what[0]) {
            case "name" -> there == null ? texts.none : there.name();
            case "damage" -> there == null ? texts.none : number(there.damage(), what[1]);
            default -> null;
        };
    }

    // ---- Numbers and names ----

    /** Takes _formatted or _short off the end. */
    private static @NotNull String[] unit(@NotNull String key) {
        for (String unit : new String[]{"_formatted", "_short"}) {
            if (key.endsWith(unit)) return new String[]{key.substring(0, key.length() - unit.length()), unit};
        }
        return new String[]{key, ""};
    }

    static @NotNull String number(double value, @NotNull String unit) {
        long whole = Math.round(value);
        // By hand, because String.format is slow and scoreboards ask for these all the time.
        if (unit.equals("_formatted")) {
            StringBuilder text = new StringBuilder(Long.toString(whole));
            for (int comma = text.length() - 3; comma > (whole < 0 ? 1 : 0); comma -= 3) text.insert(comma, ',');
            return text.toString();
        }
        if (!unit.equals("_short") || whole < 1000) return String.valueOf(whole);
        String[] names = {"k", "M", "B", "T"};
        double shown = whole / 1000.0;
        int name = 0;
        while (shown >= 999.95 && name < names.length - 1) { // 999,950 would round to 1000.0k
            shown /= 1000;
            name++;
        }
        long tenths = Math.round(shown * 10);
        return tenths / 10 + (tenths % 10 == 0 ? "" : "." + tenths % 10) + names[name];
    }

    private static int wholeNumber(@NotNull String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private @NotNull String colored(@NotNull String miniMessage) {
        if (colored.size() > 200) colored.clear(); // names from many reloads
        return colored.computeIfAbsent(miniMessage, text -> COLORED.serialize(MessageService.parse(text)));
    }
}
