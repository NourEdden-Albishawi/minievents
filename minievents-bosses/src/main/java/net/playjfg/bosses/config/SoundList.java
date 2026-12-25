package net.playjfg.bosses.config;

import org.jetbrains.annotations.NotNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every sound the bosses can make, from sounds.txt: its name, and which of Minecraft's sounds players without the resource
 * pack hear instead. The pack has one with the same name for each, see resource-pack/tools/MakeSounds.java.
 */
public final class SoundList {

    /** By boss, then by name, in the order of the file. */
    private static final Map<String, Map<String, List<String>>> ALL = read();

    private SoundList() {
    }

    /** The boss's own sounds in the resource pack. */
    public static @NotNull Map<String, List<String>> withPack(@NotNull String boss) {
        Map<String, List<String>> sounds = new LinkedHashMap<>();
        for (String name : ALL.getOrDefault(boss, Map.of()).keySet()) sounds.put(name, List.of("jfg:boss." + boss + "." + name));
        return sounds;
    }

    /** The mix of Minecraft's sounds. */
    public static @NotNull Map<String, List<String>> withoutPack(@NotNull String boss) {
        return new LinkedHashMap<>(ALL.getOrDefault(boss, Map.of()));
    }

    private static @NotNull Map<String, Map<String, List<String>>> read() {
        Map<String, Map<String, List<String>>> all = new LinkedHashMap<>();
        try (InputStream file = SoundList.class.getResourceAsStream("/sounds.txt")) {
            if (file == null) return all;
            BufferedReader reader = new BufferedReader(new InputStreamReader(file, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] words = line.trim().split("\\s+");
                all.computeIfAbsent(words[0], boss -> new LinkedHashMap<>())
                        .put(words[1], List.of(Arrays.copyOfRange(words, 2, words.length)));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return all;
    }
}
