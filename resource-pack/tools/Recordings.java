import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The free recordings in sounds/free, see sounds/CREDITS.md. A recipe calls them by a short name for their collection and the
 * name of the file: "rpg:stones_01". They're read with JOrbis, which Minecraft uses for its own sounds and comes with.
 */
final class Recordings {

    /** Where the files of a collection start. */
    static final Map<String, List<String>> COLLECTIONS = Map.ofEntries(
            Map.entry("c", List.of("80-CC0-creature-SFX/", "80-CC0-creature-sfx-2/")),
            Map.entry("rpg", List.of("80-CC0-RPG-SFX/")),
            Map.entry("fall", List.of("75-cc0-breaking-falling-hit-sfx/bfh1_")),
            Map.entry("wm", List.of("100-CC0-wood-metal-SFX/")),
            Map.entry("sfx", List.of("100-CC0-SFX/")),
            Map.entry("sfx2", List.of("100-cc0-sfx-2/sfx100v2_")),
            Map.entry("bang", List.of("25-CC0-bang-sfx/")),
            Map.entry("mud", List.of("25-CC0-mud-sfx/")),
            Map.entry("wet", List.of("40-cc0-water-splash-slime-sfx/")),
            Map.entry("hit", List.of("kenney_impactsounds/Audio/impact", "kenney_impactsounds/Audio/")),
            Map.entry("kit", List.of("kenney_rpgaudio/Audio/")));

    private final Path folder;
    private final Map<String, float[]> read = new ConcurrentHashMap<>();
    private final Set<String> used = new TreeSet<>();

    Recordings(Path folder) {
        this.folder = folder;
    }

    /** Without the silence around it. */
    float[] get(String name) {
        return read.computeIfAbsent(name, key -> {
            String file = file(key);
            synchronized (used) {
                used.add(file);
            }
            try {
                Wave.Recording recording = decode(Files.readAllBytes(folder.resolve(file)));
                float[] sound = Wave.played(recording.sound(), recording.rate(), part -> 1);
                return Wave.trimmed(sound, Wave.peak(sound) * 0.02);
            } catch (IOException ex) {
                throw new IllegalStateException(key, ex);
            }
        });
    }

    /** Every file that was needed so far. */
    Set<String> used() {
        return used;
    }

    private String file(String name) {
        String[] part = name.split(":");
        for (String start : COLLECTIONS.getOrDefault(part[0], List.of())) {
            if (Files.exists(folder.resolve(start + part[1] + ".ogg"))) return start + part[1] + ".ogg";
        }
        throw new IllegalArgumentException("There's no recording " + name);
    }

    /** Only the left side of a stereo sound: Minecraft plays sounds at a place only if they're mono. */
    static Wave.Recording decode(byte[] file) throws IOException {
        SyncState sync = new SyncState();
        StreamState stream = new StreamState();
        Page page = new Page();
        Packet packet = new Packet();
        Info info = new Info();
        Comment comment = new Comment();
        DspState state = new DspState();
        Block block = new Block(state);
        sync.init();
        info.init();
        comment.init();
        float[] all = new float[1 << 16];
        int length = 0, at = 0, headers = 0;
        boolean started = false;
        while (true) {
            int result = sync.pageout(page);
            if (result == 0) {
                int size = Math.min(4096, file.length - at);
                if (size <= 0) break;
                int into = sync.buffer(size);
                System.arraycopy(file, at, sync.data, into, size);
                sync.wrote(size);
                at += size;
                continue;
            }
            if (result < 0) throw new IOException("A broken page");
            if (!started) {
                stream.init(page.serialno());
                started = true;
            }
            stream.pagein(page);
            while ((result = stream.packetout(packet)) != 0) {
                if (result < 0) throw new IOException("Something is missing");
                if (headers < 3) {
                    if (info.synthesis_headerin(comment, packet) < 0) throw new IOException("Not a Vorbis sound");
                    if (++headers == 3) {
                        state.synthesis_init(info);
                        block.init(state);
                    }
                    continue;
                }
                if (block.synthesis(packet) != 0) throw new IOException("A broken packet");
                state.synthesis_blockin(block);
                float[][][] sides = new float[1][][];
                int[] from = new int[info.channels];
                int count;
                while ((count = state.synthesis_pcmout(sides, from)) > 0) {
                    if (length + count > all.length) all = java.util.Arrays.copyOf(all, Math.max(all.length * 2, length + count));
                    System.arraycopy(sides[0][0], from[0], all, length, count);
                    length += count;
                    state.synthesis_read(count);
                }
            }
        }
        return new Wave.Recording(java.util.Arrays.copyOf(all, length), info.rate);
    }
}
