package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.SoundList;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The sounds of one fight. Players with the resource pack hear the boss's own ones, everyone else a mix of Minecraft's.
 * Each has a name, like "earthquake-hit", and can be changed under that name in the boss's file.
 */
final class BossSounds {

    /** How far the pack's sounds can be heard, see attenuation_distance in its sounds.json. A volume above 1 makes it farther. */
    private static final double PACK_RANGE = 48;
    private static final double USUAL_RANGE = 16;
    /** Less than a tick. In a crowd it's a little less than what the fastest rows of sounds have between two of them. */
    private static final long MOMENT_NANOS = TimeUnit.MILLISECONDS.toNanos(40), CROWD_MOMENT_NANOS = TimeUnit.MILLISECONDS.toNanos(190);

    private final Plugin plugin;
    private final BossesConfig.Sounds settings;
    private final Predicate<Player> hasPack;
    /** Who is near a place. */
    private final BiFunction<Location, Double, Collection<Player>> listeners;
    private final BooleanSupplier crowded;
    private final Map<String, List<ConfigSound>> withPack;
    private final Map<String, List<ConfigSound>> withoutPack;

    /** How often a sound was played at about the same moment. */
    private record Crowd(long since, int size) {}
    private final Map<String, Crowd> crowds = new ConcurrentHashMap<>();

    BossSounds(@NotNull Plugin plugin, @NotNull String boss, @NotNull BossesConfig.Sounds settings, @NotNull Predicate<Player> hasPack,
               @NotNull BiFunction<Location, Double, Collection<Player>> listeners, @NotNull BooleanSupplier crowded) {
        this.plugin = plugin;
        this.settings = settings;
        this.hasPack = hasPack;
        this.listeners = listeners;
        this.crowded = crowded;
        this.withPack = read(SoundList.withPack(boss), settings.withPack);
        this.withoutPack = read(SoundList.withoutPack(boss), settings.withoutPack);
    }

    /** What the file doesn't have, for example because it's older, is as usual. An empty list is no sound. */
    private static @NotNull Map<String, List<ConfigSound>> read(@NotNull Map<String, List<String>> usual, @Nullable Map<String, List<String>> changed) {
        if (changed != null) {
            changed.forEach((name, sounds) -> usual.put(name, sounds == null ? List.of() : sounds));
        }
        Map<String, List<ConfigSound>> all = new HashMap<>();
        usual.forEach((name, sounds) -> all.put(name, ConfigSound.parse(sounds)));
        return all;
    }

    /**
     * Any thread.
     *
     * @param from  what makes the sound, so it moves along with it, or null. Only for players who see it.
     * @param pitch 1 = as it is
     */
    void play(@NotNull String name, @NotNull Location at, @Nullable Entity from, float pitch) {
        if (!settings.enabled) return;
        List<ConfigSound> own = withPack.getOrDefault(name, List.of()), usual = withoutPack.getOrDefault(name, List.of());
        if (own.isEmpty() && usual.isEmpty()) return;

        boolean crowd = crowded.getAsBoolean();
        float share = share(name, crowd ? CROWD_MOMENT_NANOS : MOMENT_NANOS);
        double range = Math.max(1, settings.range);
        for (ConfigSound sound : usual) range = Math.max(range, USUAL_RANGE * sound.volume() * settings.volume);
        // A quieter one isn't heard as far. So when an attack hits a hundred players at once, everyone hears the few
        // sounds closest to them, and not a hundred. The one who was hit always hears it.
        range *= crowd ? share * share : share;
        // Bound to something their games don't know, they wouldn't hear anything.
        Set<Player> see = from == null ? Set.of() : from.getTrackedBy();
        for (Player player : listeners.apply(at, range)) {
            boolean pack = hasPack.test(player);
            List<ConfigSound> sounds = pack ? own : usual;
            if (sounds.isEmpty()) continue;
            if (Bukkit.isOwnedByCurrentRegion(player)) {
                play(player, sounds, at, pack && see.contains(player) ? from : null, pack, pitch, share);
            } else if (plugin.isEnabled()) {
                player.getScheduler().run(plugin, t -> play(player, sounds, at, null, pack, pitch, share), null);
            }
        }
    }

    /** Nine minions that appear together would be nine times as loud as one. So each further one is quieter than the one before. */
    private float share(@NotNull String name, long moment) {
        long now = System.nanoTime();
        Crowd crowd = crowds.merge(name, new Crowd(now, 1),
                (last, first) -> now - last.since > moment ? first : new Crowd(last.since, last.size + 1));
        return (float) (1 / Math.sqrt(crowd.size));
    }

    private void play(@NotNull Player player, @NotNull List<ConfigSound> sounds, @NotNull Location at, @Nullable Entity from,
                      boolean pack, float pitch, float share) {
        for (ConfigSound sound : sounds) {
            if (sound.later() == 0) play(player, sound, at, from, pack, pitch, share);
            else if (plugin.isEnabled()) {
                player.getScheduler().runDelayed(plugin, t -> play(player, sound, at, null, pack, pitch, share), null, sound.later());
            }
        }
    }

    private void play(@NotNull Player player, @NotNull ConfigSound sound, @NotNull Location at, @Nullable Entity from,
                      boolean pack, float pitch, float share) {
        if (player.getWorld() != at.getWorld()) return; // went somewhere else in the meantime
        float volume = (float) Math.max(0, sound.volume() * settings.volume);
        if (pack && volume > 0 && settings.range > PACK_RANGE) volume = (float) Math.max(volume, settings.range / PACK_RANGE);
        volume *= share;
        float high = Math.clamp(sound.pitch() * pitch, 0.5f, 2f);
        if (from != null) player.playSound(from, sound.key(), SoundCategory.HOSTILE, volume, high);
        else player.playSound(at, sound.key(), SoundCategory.HOSTILE, volume, high);
    }
}
