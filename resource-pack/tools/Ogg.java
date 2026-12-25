import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Writes .ogg files (Ogg Vorbis, the only kind of sound Minecraft plays). The compression itself is done by the Vorbis
 * library in FFmpeg's avcodec .dll, which many programs bring along, OBS Studio for example.
 */
final class Ogg {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final int FLOAT_PLANAR = 8, NO_TIME = 1; // AV_SAMPLE_FMT_FLTP
    private static final int QUALITY = 118; // FF_QP2LAMBDA

    private final SymbolLookup codec, util;

    /** @param folder where avcodec-*.dll and avutil-*.dll are */
    Ogg(Path folder) throws Throwable {
        SymbolLookup windows = SymbolLookup.libraryLookup("kernel32", Arena.global());
        MethodHandle look = LINKER.downcallHandle(windows.findOrThrow("SetDllDirectoryW"), FunctionDescriptor.of(JAVA_INT, ADDRESS));
        int ignored = (int) look.invoke(Arena.global().allocateFrom(folder.toString(), StandardCharsets.UTF_16LE));
        util = SymbolLookup.libraryLookup(dll(folder, "avutil"), Arena.global());
        codec = SymbolLookup.libraryLookup(dll(folder, "avcodec"), Arena.global());
    }

    private static Path dll(Path folder, String name) throws Exception {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().matches(name + "-\\d+\\.dll")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("There's no " + name + "-….dll in " + folder));
        }
    }

    private static MethodHandle function(SymbolLookup library, String name, ValueLayout result, ValueLayout... arguments) {
        FunctionDescriptor shape = result == null ? FunctionDescriptor.ofVoid(arguments) : FunctionDescriptor.of(result, arguments);
        return LINKER.downcallHandle(library.findOrThrow(name), shape);
    }

    /** Where a setting is in FFmpeg's structures. That changes between versions, so it's looked up. */
    private long offset(MemorySegment object, String option, Arena arena) throws Throwable {
        MemorySegment found = (MemorySegment) function(util, "av_opt_find", ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT)
                .invoke(object, arena.allocateFrom(option), MemorySegment.NULL, 0, 0);
        if (found.address() == 0) throw new IllegalStateException("FFmpeg has no setting " + option);
        return found.reinterpret(24).get(JAVA_INT, 16);
    }

    /**
     * @param sound   one channel, from -1 to 1
     * @param quality 0 to 10, 3 is good for speech
     */
    byte[] encode(float[] sound, int rate, double quality) throws Throwable {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment encoder = (MemorySegment) function(codec, "avcodec_find_encoder_by_name", ADDRESS, ADDRESS).invoke(arena.allocateFrom("libvorbis"));
            if (encoder.address() == 0) throw new IllegalStateException("This avcodec can't write Vorbis");
            MemorySegment context = ((MemorySegment) function(codec, "avcodec_alloc_context3", ADDRESS, ADDRESS).invoke(encoder)).reinterpret(4096);
            MethodHandle set = function(util, "av_opt_set", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_INT);
            String[][] options = {{"ar", "" + rate}, {"ch_layout", "mono"}, {"flags", "+qscale"}, {"global_quality", "" + Math.round(quality * QUALITY)}};
            for (String[] option : options) check((int) set.invoke(context, arena.allocateFrom(option[0]), arena.allocateFrom(option[1]), 0), "set " + option[0]);
            long rateAt = offset(context, "ar", arena), flagsAt = offset(context, "flags2", arena), timeAt = offset(context, "pkt_timebase", arena) - 8;
            if (offset(context, "ch_layout", arena) != rateAt + 8) throw new IllegalStateException("This version of FFmpeg isn't supported");
            context.set(JAVA_INT, rateAt + 4, FLOAT_PLANAR);
            context.set(JAVA_INT, timeAt, 1);
            context.set(JAVA_INT, timeAt + 4, rate);
            check((int) function(codec, "avcodec_open2", JAVA_INT, ADDRESS, ADDRESS, ADDRESS).invoke(context, encoder, MemorySegment.NULL), "open the encoder");

            long extraAt = (flagsAt + 4 + 7) / 8 * 8;
            int extraSize = context.get(JAVA_INT, extraAt + 8);
            byte[] headers = context.get(ADDRESS, extraAt).reinterpret(extraSize).toArray(JAVA_BYTE);
            List<byte[]> packets = new ArrayList<>(), start = split(headers);
            int frameSize = context.get(JAVA_INT, offset(context, "frame_size", arena));

            MemorySegment packet = ((MemorySegment) function(codec, "av_packet_alloc", ADDRESS).invoke()).reinterpret(104);
            MethodHandle send = function(codec, "avcodec_send_frame", JAVA_INT, ADDRESS, ADDRESS);
            for (int at = 0; at < sound.length; at += frameSize) {
                MemorySegment frame = frame(sound, at, Math.min(frameSize, sound.length - at), rate, arena);
                check((int) send.invoke(context, frame), "send a frame");
                freeFrame(frame, arena);
                receive(context, packet, packets);
            }
            check((int) send.invoke(context, MemorySegment.NULL), "finish");
            receive(context, packet, packets);
            MemorySegment pointer = arena.allocateFrom(ADDRESS, packet);
            function(codec, "av_packet_free", null, ADDRESS).invoke(pointer);
            pointer.set(ADDRESS, 0, context);
            function(codec, "avcodec_free_context", null, ADDRESS).invoke(pointer);
            return file(start, packets, sound.length);
        }
    }

    private MemorySegment frame(float[] sound, int from, int count, int rate, Arena arena) throws Throwable {
        MemorySegment frame = ((MemorySegment) function(util, "av_frame_alloc", ADDRESS).invoke()).reinterpret(512);
        // The channels are described near the end of the structure, right after the four crop values and one pointer.
        // The best guess of the time before it is "unknown" in a new frame, which makes it easy to find.
        long guess = -1;
        for (long at = 256; at < 360; at += 8) if (frame.get(JAVA_LONG, at) == Long.MIN_VALUE) guess = at;
        if (guess < 0) throw new IllegalStateException("This version of FFmpeg isn't supported");
        long channelsAt = guess + 80;
        frame.set(JAVA_INT, 112, count);
        frame.set(JAVA_INT, 116, FLOAT_PLANAR);
        function(util, "av_channel_layout_default", null, ADDRESS, JAVA_INT).invoke(frame.asSlice(channelsAt), 1);
        check((int) function(util, "av_frame_get_buffer", JAVA_INT, ADDRESS, JAVA_INT).invoke(frame, 0), "make a frame");
        MemorySegment data = frame.get(ADDRESS, 0).reinterpret(count * 4L);
        for (int i = 0; i < count; i++) data.setAtIndex(JAVA_FLOAT, i, sound[from + i]);
        return frame;
    }

    private void freeFrame(MemorySegment frame, Arena arena) throws Throwable {
        function(util, "av_frame_free", null, ADDRESS).invoke(arena.allocateFrom(ADDRESS, frame));
    }

    private void receive(MemorySegment context, MemorySegment packet, List<byte[]> packets) throws Throwable {
        MethodHandle receive = function(codec, "avcodec_receive_packet", JAVA_INT, ADDRESS, ADDRESS);
        while ((int) receive.invoke(context, packet) >= 0) {
            packets.add(packet.get(ADDRESS, 24).reinterpret(packet.get(JAVA_INT, 32)).toArray(JAVA_BYTE));
            function(codec, "av_packet_unref", null, ADDRESS).invoke(packet);
        }
    }

    private static void check(int result, String what) {
        if (result < 0) throw new IllegalStateException("FFmpeg couldn't " + what + " (" + result + ")");
    }

    /** The three packets every Vorbis file starts with. */
    private static List<byte[]> split(byte[] all) {
        int at = 1;
        int[] length = new int[2];
        for (int i = 0; i < 2; i++) {
            int part;
            do {
                part = all[at++] & 0xFF;
                length[i] += part;
            } while (part == 255);
        }
        return List.of(java.util.Arrays.copyOfRange(all, at, at + length[0]),
                java.util.Arrays.copyOfRange(all, at + length[0], at + length[0] + length[1]),
                java.util.Arrays.copyOfRange(all, at + length[0] + length[1], all.length));
    }

    // ---- The file around the packets ----

    private static byte[] file(List<byte[]> start, List<byte[]> packets, long samples) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int sizes = start.getFirst()[28] & 0xFF, small = 1 << (sizes & 15), large = 1 << (sizes >> 4), number = 0;
        page(out, start.subList(0, 1), 0, 2, number++);
        page(out, start.subList(1, 3), 0, 0, number++);
        List<byte[]> together = new ArrayList<>();
        long done = 0;
        int before = 0, segments = 0;
        for (int i = 0; i < packets.size(); i++) {
            byte[] packet = packets.get(i);
            int size = (packet[0] >> 1 & 1) == 1 ? large : small; // the encoder has two kinds of blocks
            if (before > 0) done += (before + size) / 4;
            before = size;
            together.add(packet);
            segments += packet.length / 255 + 1;
            boolean last = i == packets.size() - 1;
            if (!last && segments + packets.get(i + 1).length / 255 + 1 <= 255 && together.size() < 40) continue;
            page(out, together, last ? samples : Math.min(done, samples), last ? 4 : 0, number++);
            together.clear();
            segments = 0;
        }
        return out.toByteArray();
    }

    private static void page(ByteArrayOutputStream out, List<byte[]> packets, long granule, int flags, int number) {
        ByteArrayOutputStream table = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
        for (byte[] packet : packets) {
            for (int left = packet.length; left >= 0; left -= 255) table.write(Math.min(255, left));
            body.writeBytes(packet);
        }
        if (table.size() > 255) throw new IllegalStateException("page too long");
        java.nio.ByteBuffer page = java.nio.ByteBuffer.allocate(27 + table.size() + body.size()).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        page.put("OggS".getBytes(StandardCharsets.US_ASCII)).put((byte) 0).put((byte) flags).putLong(granule).putInt(1).putInt(number).putInt(0);
        page.put((byte) table.size()).put(table.toByteArray()).put(body.toByteArray());
        int sum = 0;
        for (byte value : page.array()) {
            sum ^= (value & 0xFF) << 24;
            for (int bit = 0; bit < 8; bit++) sum = sum < 0 ? sum << 1 ^ 0x04C11DB7 : sum << 1;
        }
        page.putInt(22, sum);
        out.writeBytes(page.array());
    }
}
