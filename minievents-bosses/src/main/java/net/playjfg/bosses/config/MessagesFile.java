package net.playjfg.bosses.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * messages.yml: every text that players read, except the names and descriptions of items and menus. The texts stay in the
 * settings they belong to (fields marked with {@link Text}); this only reads them from and writes them to one file.
 */
final class MessagesFile {

    private static final List<String> HEADER = List.of(
            "Everything the bosses plugin says. Item names are in custom-items.yml, menus in config.yml and boss names in the bosses folder.",
            "MiniMessage format: https://docs.papermc.io/adventure/minimessage/format - a text set to \"\" or a list set to [] isn't sent.",
            "Changes apply on /boss reload.");

    private static final Map<String, String> ABOUT = new LinkedHashMap<>();

    static {
        ABOUT.put("titan", "---- The bosses. <boss> works in all of their messages. ----");
        ABOUT.put("items", "---- Custom items ----");
        ABOUT.put("summoning", "---- The Summoning Eye and its menu ----");
        ABOUT.put("shards-reactor", "---- The Shards Reactor ----");
        ABOUT.put("resource-pack", "---- The resource pack, /boss pack ----");
        ABOUT.put("placeholders", "---- What placeholders show when there's no number ----");
        ABOUT.put("commands", "---- /boss ----");
    }

    private MessagesFile() {
    }

    /** Every text there is, in the order of the file. */
    static @NotNull List<ConfigTree.Entry> entries(@NotNull BossesConfig live, @NotNull BossesConfig fresh) {
        List<ConfigTree.Entry> out = new ArrayList<>();
        ConfigTree.texts(live.titan, fresh.titan, false, List.of("titan"), out);
        ConfigTree.texts(live.frostWarden, fresh.frostWarden, false, List.of("frost-warden"), out);
        ConfigTree.texts(live.bloodReaver, fresh.bloodReaver, false, List.of("blood-reaver"), out);
        ConfigTree.texts(live.beastmaster, fresh.beastmaster, false, List.of("beastmaster"), out);
        ConfigTree.texts(live.customItems, fresh.customItems, false, List.of("items"), out);
        ConfigTree.texts(live.summoning, fresh.summoning, true, List.of("summoning"), out);
        ConfigTree.texts(live.reactor, fresh.reactor, false, List.of("shards-reactor"), out);
        ConfigTree.texts(live.resourcePack, fresh.resourcePack, false, List.of("resource-pack"), out);
        ConfigTree.texts(live.placeholders, fresh.placeholders, true, List.of("placeholders"), out);
        ConfigTree.texts(live.commands, fresh.commands, true, List.of("commands"), out);
        return out;
    }

    /**
     * Puts the saved texts into the settings, and the defaults where none is saved.
     *
     * @return the complete file as it should be now
     */
    static @NotNull String apply(@NotNull BossesConfig live, @NotNull BossesConfig fresh, @NotNull Map<?, ?> saved) {
        StringBuilder file = new StringBuilder();
        for (String line : HEADER) file.append("# ").append(line).append('\n');
        List<String> open = List.of(); // the sections the last text was in
        for (ConfigTree.Entry entry : entries(live, fresh)) {
            List<String> path = entry.path(), parents = path.subList(0, path.size() - 1);
            int same = 0;
            while (same < open.size() && same < parents.size() && open.get(same).equals(parents.get(same))) same++;
            for (int depth = same; depth < parents.size(); depth++) {
                if (depth == 0) {
                    file.append('\n');
                    if (ABOUT.containsKey(parents.getFirst())) file.append("# ").append(ABOUT.get(parents.getFirst())).append('\n');
                }
                file.append("  ".repeat(depth)).append(parents.get(depth)).append(":\n");
            }
            open = parents;

            String indent = "  ".repeat(path.size() - 1);
            for (String comment : entry.comments()) file.append(indent).append("# ").append(comment).append('\n');
            if (entry.field() == null) {
                file.append(indent).append(path.getLast()).append(":\n");
                open = path;
                continue;
            }
            Object value = merge(entry.fallback(), find(saved, path));
            entry.set(value);
            file.append(indent).append(path.getLast()).append(':');
            write(file, indent, value);
        }
        return file.toString();
    }

    /** What's saved in the shape the setting needs, even if someone wrote a line where a list belongs. */
    private static @NotNull Object merge(@Nullable Object fallback, @Nullable Object saved) {
        if (fallback instanceof Map<?, ?> defaults) {
            Map<String, String> merged = new LinkedHashMap<>();
            defaults.forEach((key, value) -> merged.put(String.valueOf(key), String.valueOf(value)));
            // Entries that are newer than the file are added. To turn one off, set it to "" instead of deleting it.
            if (saved instanceof Map<?, ?> values) values.forEach((key, value) -> merged.put(String.valueOf(key), text(value)));
            return merged;
        }
        if (fallback instanceof List<?>) {
            if (saved == null) return fallback;
            return saved instanceof List<?> lines ? lines.stream().map(MessagesFile::text).toList() : List.of(text(saved));
        }
        if (saved == null) return fallback == null ? "" : fallback;
        return saved instanceof List<?> lines ? String.join("<newline>", lines.stream().map(MessagesFile::text).toList()) : text(saved);
    }

    private static @NotNull String text(@Nullable Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static @Nullable Object find(@NotNull Map<?, ?> values, @NotNull List<String> path) {
        Object value = values;
        for (String key : path) {
            if (!(value instanceof Map<?, ?> section)) return null;
            value = section.get(key);
        }
        return value;
    }

    private static void write(@NotNull StringBuilder file, @NotNull String indent, @NotNull Object value) {
        switch (value) {
            case Map<?, ?> entries when entries.isEmpty() -> file.append(" {}\n");
            case Map<?, ?> entries -> {
                file.append('\n');
                entries.forEach((key, text) -> file.append(indent).append("  ").append(plainKey(String.valueOf(key))).append(": ")
                        .append(quote(String.valueOf(text))).append('\n'));
            }
            case List<?> lines when lines.isEmpty() -> file.append(" []\n");
            case List<?> lines -> {
                file.append('\n');
                for (Object line : lines) file.append(indent).append("- ").append(quote(String.valueOf(line))).append('\n');
            }
            default -> file.append(' ').append(quote(String.valueOf(value))).append('\n');
        }
    }

    private static @NotNull String plainKey(@NotNull String key) {
        return key.matches("[A-Za-z][A-Za-z0-9_-]*") && !key.matches("(?i)y|n|yes|no|on|off|true|false|null") ? key : quote(key);
    }

    /** Single quotes, because then nothing in a text needs a backslash. Only control characters can't be written that way. */
    private static @NotNull String quote(@NotNull String text) {
        if (text.chars().noneMatch(Character::isISOControl)) return "'" + text.replace("'", "''") + "'";
        StringBuilder out = new StringBuilder("\"");
        text.chars().forEach(c -> {
            if (c == '"' || c == '\\') out.append('\\').append((char) c);
            else if (Character.isISOControl(c)) out.append(String.format("\\u%04x", c));
            else out.append((char) c);
        });
        return out.append('"').toString();
    }
}
