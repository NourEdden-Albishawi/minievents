package net.playjfg.bosses.core;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A "sound:volume:pitch" or just "sound" setting, read once per fight instead of every time it's played. Unknown sounds are
 * ignored by the client.
 *
 * @param later how many ticks after the others of its list it comes, a fourth number
 */
record ConfigSound(@NotNull String key, float volume, float pitch, int later) {

    static @NotNull List<ConfigSound> parse(@NotNull List<String> entries) {
        List<ConfigSound> sounds = new ArrayList<>(entries.size());
        for (String entry : entries) {
            String[] parts = entry.split(":");
            if (parts.length == 0 || parts[0].isBlank()) continue;
            // "minecraft:block.anvil.land:1:1" has the namespace as its own part. A volume is never a word.
            int offset = parts.length > 1 && !parts[1].isBlank() && Character.isLetter(parts[1].trim().charAt(0)) ? 1 : 0;
            String key = offset == 1 ? parts[0] + ":" + parts[1] : parts[0];
            sounds.add(new ConfigSound(key.trim().toLowerCase(Locale.ROOT), number(parts, 1 + offset, 1), number(parts, 2 + offset, 1),
                    (int) Math.clamp(number(parts, 3 + offset, 0), 0, 1200)));
        }
        return List.copyOf(sounds);
    }

    private static float number(@NotNull String[] parts, int index, float usual) {
        if (index >= parts.length) return usual;
        try {
            return Float.parseFloat(parts[index].trim());
        } catch (NumberFormatException ex) {
            return usual;
        }
    }
}
