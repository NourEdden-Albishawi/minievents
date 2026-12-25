package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Exclude;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Walks through settings objects and their sections. Only used while files are read. */
final class ConfigTree {

    private ConfigTree() {
    }

    /**
     * One text of messages.yml, or a section with a comment if there's no field.
     *
     * @param path     its keys, the first one is the section
     * @param fallback its default
     */
    record Entry(@NotNull List<String> path, @NotNull Object owner, @Nullable Field field, @Nullable Object fallback,
                 @NotNull List<String> comments) {

        void set(@NotNull Object value) {
            write(field, owner, value);
        }
    }

    /**
     * Finds every text below {@code live}.
     *
     * @param fresh the same settings with nothing changed, for the defaults
     * @param all   everything in here is a text, marked or not
     */
    static void texts(@NotNull Object live, @NotNull Object fresh, boolean all, @NotNull List<String> path, @NotNull List<Entry> out) {
        for (Field field : fields(live.getClass())) {
            boolean text = all || field.isAnnotationPresent(Text.class);
            if (!text && field.isAnnotationPresent(Exclude.class)) continue;
            List<String> here = new ArrayList<>(path);
            here.add(key(field));
            Object fallback = read(field, fresh);
            if (fallback instanceof OkaeriConfig section) {
                if (text) out.add(new Entry(here, live, null, null, comments(field)));
                Object value = read(field, live);
                if (value == null) write(field, live, value = section); // an empty section in the file
                texts(value, section, text, here, out);
            } else if (text) {
                out.add(new Entry(here, live, field, fallback, comments(field)));
            }
        }
    }

    /**
     * The config library gives a setting that's missing inside a section the default of that kind of section, which isn't
     * always the default of that place. This puts the right one there.
     *
     * @param saved what's in the file
     * @return true if something was missing
     */
    static boolean fillMissing(@NotNull Object live, @NotNull Object fresh, @NotNull Map<?, ?> saved) {
        boolean changed = false;
        for (Field field : fields(live.getClass())) {
            if (field.isAnnotationPresent(Exclude.class)) continue;
            Object there = saved.get(key(field)), wanted = read(field, fresh), value = read(field, live);
            if (there == null) {
                if (wanted == null || wanted.equals(value)) continue;
                write(field, live, wanted);
                changed = true;
            } else if (there instanceof Map<?, ?> section) {
                changed |= fill(value, wanted, section);
            }
        }
        return changed;
    }

    private static boolean fill(@Nullable Object live, @Nullable Object fresh, @NotNull Map<?, ?> saved) {
        if (live instanceof OkaeriConfig && fresh instanceof OkaeriConfig) return fillMissing(live, fresh, saved);
        boolean changed = false;
        if (live instanceof Map<?, ?> entries && fresh instanceof Map<?, ?> defaults) {
            for (Map.Entry<?, ?> entry : entries.entrySet()) {
                if (saved.get(entry.getKey()) instanceof Map<?, ?> section && entry.getValue() instanceof OkaeriConfig) {
                    changed |= fill(entry.getValue(), defaults.get(entry.getKey()), section);
                }
            }
        }
        return changed;
    }

    private static @NotNull List<Field> fields(@NotNull Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> each = type; each != null && each != OkaeriConfig.class && each != Object.class; each = each.getSuperclass()) {
            for (Field field : each.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) fields.add(field);
            }
        }
        return fields;
    }

    static @NotNull String key(@NotNull Field field) {
        CustomKey custom = field.getAnnotation(CustomKey.class);
        return custom == null ? field.getName() : custom.value();
    }

    private static @NotNull List<String> comments(@NotNull Field field) {
        return Arrays.stream(field.getAnnotationsByType(Comment.class)).flatMap(comment -> Arrays.stream(comment.value())).toList();
    }

    private static @Nullable Object read(@NotNull Field field, @NotNull Object owner) {
        try {
            return field.get(owner);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(field + " has to be public", ex);
        }
    }

    private static void write(@NotNull Field field, @NotNull Object owner, @NotNull Object value) {
        try {
            field.set(owner, value);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(field + " has to be public", ex);
        }
    }
}
