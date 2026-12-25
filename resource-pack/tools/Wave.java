import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

/** Everything that can be done to a sound: one channel, 44100 samples a second, from -1 to 1. */
final class Wave {

    static final int RATE = 44100;

    interface Curve { double at(double part); }

    private Wave() {
    }

    static int samples(double seconds) {
        return (int) Math.round(seconds * RATE);
    }

    /** A curve through these points: position from 0 to 1, value, position, value... */
    static Curve curve(double... points) {
        return part -> {
            if (part <= points[0]) return points[1];
            for (int i = 2; i < points.length; i += 2) {
                if (part > points[i]) continue;
                double along = (part - points[i - 2]) / (points[i] - points[i - 2]);
                along = along * along * (3 - 2 * along);
                return points[i - 1] + (points[i + 1] - points[i - 1]) * along;
            }
            return points[points.length - 1];
        };
    }

    // ---- Files ----

    /** One channel of a file, with its own rate. */
    record Recording(float[] sound, int rate) { }

    /** As a .wav file with 16 bits. */
    static void write(Path path, float[] sound) throws Exception {
        ByteBuffer out = ByteBuffer.allocate(44 + sound.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46464952).putInt(36 + sound.length * 2).putInt(0x45564157).putInt(0x20746D66).putInt(16);
        out.putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        out.putInt(0x61746164).putInt(sound.length * 2);
        for (float value : sound) out.putShort((short) Math.round(Math.clamp(value, -1f, 1f) * 32767));
        Files.write(path, out.array());
    }

    // ---- Time and pitch ----

    /** Plays a recording at another speed, which also changes how deep it is. The speed can change along the way. */
    static float[] played(float[] in, int rate, Curve speed) {
        double[] at = new double[(int) (in.length * 6L * RATE / rate)];
        int count = 0;
        for (double position = 0; position < in.length - 1 && count < at.length; count++) {
            at[count] = position;
            position += speed.at(position / in.length) * rate / RATE;
        }
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            int middle = (int) at[i];
            float[] between = BETWEEN[(int) ((at[i] - middle) * BETWEEN.length)];
            float sum = 0;
            for (int k = Math.max(0, REACH - 1 - middle); k < REACH * 2 && middle + k - REACH + 1 < in.length; k++) sum += in[middle + k - REACH + 1] * between[k];
            out[i] = sum;
        }
        return out;
    }

    /** How much every neighbor counts for a value between two samples. */
    private static final int REACH = 16;
    private static final float[][] BETWEEN = new float[1024][REACH * 2];

    static {
        for (int part = 0; part < BETWEEN.length; part++) for (int k = 0; k < REACH * 2; k++) {
            double d = k - REACH + 1 - (part + 0.5) / BETWEEN.length;
            BETWEEN[part][k] = (float) (Math.sin(Math.PI * d) / (Math.PI * d) * (0.5 + 0.5 * Math.cos(Math.PI * Math.clamp(d / REACH, -1, 1))));
        }
    }

    /** Longer or shorter without a change of the pitch: short pieces are laid over each other where they fit best. */
    static float[] stretched(float[] in, double factor) {
        int piece = samples(0.046), step = piece / 2, search = samples(0.012);
        float[] out = new float[(int) (in.length * factor) + piece], weight = new float[out.length];
        int before = 0;
        for (int at = 0; at + piece < out.length; at += step) {
            int wanted = (int) (at / factor), best = wanted;
            if (at > 0) {
                double most = -Double.MAX_VALUE;
                int natural = before + step;
                for (int shift = -search; shift <= search; shift += 4) {
                    int from = wanted + shift;
                    if (from < 0 || from + step >= in.length || natural + step >= in.length) continue;
                    double same = 0, power = 1e-6;
                    for (int i = 0; i < step; i += 4) {
                        same += in[from + i] * in[natural + i];
                        power += in[from + i] * in[from + i];
                    }
                    if (same / Math.sqrt(power) > most) {
                        most = same / Math.sqrt(power);
                        best = from;
                    }
                }
            }
            before = best;
            for (int i = 0; i < piece && best + i < in.length; i++) {
                if (best + i < 0) continue;
                float window = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / piece));
                out[at + i] += in[best + i] * window;
                weight[at + i] += window;
            }
        }
        for (int i = 0; i < out.length; i++) if (weight[i] > 0.1f) out[i] /= weight[i];
        return Arrays.copyOf(out, (int) (in.length * factor));
    }

    /** Deeper or higher, as long as before. */
    static float[] shifted(float[] in, double halfTones) {
        double speed = Math.pow(2, halfTones / 12);
        return fitted(stretched(played(in, RATE, part -> speed), speed), in.length);
    }

    static float[] fitted(float[] in, int length) {
        return Arrays.copyOf(in, length);
    }

    /** Without the silence before and after it. */
    static float[] trimmed(float[] in, double threshold) {
        int from = 0, to = in.length;
        while (from < to && Math.abs(in[from]) < threshold) from++;
        while (to > from && Math.abs(in[to - 1]) < threshold) to--;
        return Arrays.copyOfRange(in, Math.max(0, from - samples(0.015)), Math.min(in.length, to + samples(0.03)));
    }

    /** Lays a second sound over the first one. */
    static float[] mixed(float[] in, float[] other, double loud, double fromSecond) {
        int from = samples(fromSecond);
        float[] out = Arrays.copyOf(in, Math.max(in.length, from + other.length));
        for (int i = 0; i < other.length; i++) out[from + i] += (float) (other[i] * loud);
        return out;
    }

    static float[] louder(float[] in, double times) {
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) out[i] = (float) (in[i] * times);
        return out;
    }

    /** Louder and softer along the way. */
    static float[] shaped(float[] in, Curve loud) {
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) out[i] = (float) (in[i] * loud.at(i / (double) in.length));
        return out;
    }

    static float[] faded(float[] in, double inSeconds, double outSeconds) {
        float[] out = in.clone();
        int a = Math.min(in.length, samples(inSeconds)), b = Math.min(in.length, samples(outSeconds));
        for (int i = 0; i < a; i++) out[i] *= (float) (0.5 - 0.5 * Math.cos(Math.PI * i / a));
        for (int i = 0; i < b; i++) out[in.length - 1 - i] *= (float) (0.5 - 0.5 * Math.cos(Math.PI * i / b));
        return out;
    }

    // ---- Tone ----

    enum Kind { LOW_PASS, HIGH_PASS, BAND, PEAK, LOW_SHELF, HIGH_SHELF }

    static float[] filtered(float[] in, Kind kind, double hertz, double q, double decibels) {
        double w = 2 * Math.PI * Math.min(hertz, RATE * 0.47) / RATE, cos = Math.cos(w), alpha = Math.sin(w) / (2 * q), a = Math.pow(10, decibels / 40);
        double root = 2 * Math.sqrt(a) * alpha, b0, b1, b2, a0, a1, a2;
        switch (kind) {
            case LOW_PASS -> { b0 = b2 = (1 - cos) / 2; b1 = 1 - cos; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case HIGH_PASS -> { b0 = b2 = (1 + cos) / 2; b1 = -1 - cos; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case BAND -> { b0 = alpha; b1 = 0; b2 = -alpha; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case PEAK -> { b0 = 1 + alpha * a; b1 = -2 * cos; b2 = 1 - alpha * a; a0 = 1 + alpha / a; a1 = -2 * cos; a2 = 1 - alpha / a; }
            case LOW_SHELF -> {
                b0 = a * (a + 1 - (a - 1) * cos + root); b1 = 2 * a * (a - 1 - (a + 1) * cos); b2 = a * (a + 1 - (a - 1) * cos - root);
                a0 = a + 1 + (a - 1) * cos + root; a1 = -2 * (a - 1 + (a + 1) * cos); a2 = a + 1 + (a - 1) * cos - root;
            }
            default -> {
                b0 = a * (a + 1 + (a - 1) * cos + root); b1 = -2 * a * (a - 1 + (a + 1) * cos); b2 = a * (a + 1 + (a - 1) * cos - root);
                a0 = a + 1 - (a - 1) * cos + root; a1 = 2 * (a - 1 - (a + 1) * cos); a2 = a + 1 - (a - 1) * cos - root;
            }
        }
        float[] out = new float[in.length];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < in.length; i++) {
            double y = (b0 * in[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
            x2 = x1;
            x1 = in[i];
            y2 = y1;
            y1 = y;
            out[i] = (float) y;
        }
        return out;
    }

    static float[] lowPass(float[] in, double hertz) { return filtered(in, Kind.LOW_PASS, hertz, 0.707, 0); }
    static float[] highPass(float[] in, double hertz) { return filtered(in, Kind.HIGH_PASS, hertz, 0.707, 0); }
    static float[] boost(float[] in, double hertz, double wide, double decibels) { return filtered(in, Kind.PEAK, hertz, wide, decibels); }
    static float[] bass(float[] in, double hertz, double decibels) { return filtered(in, Kind.LOW_SHELF, hertz, 0.707, decibels); }
    static float[] treble(float[] in, double hertz, double decibels) { return filtered(in, Kind.HIGH_SHELF, hertz, 0.707, decibels); }

    /** Overdriven, like a loudspeaker that can't take any more: the more, the angrier. */
    static float[] driven(float[] in, double amount) {
        double most = Math.tanh(amount), strongest = peak(in) + 1e-9, middle = Math.tanh(0.12); // off the middle it sounds rougher
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) out[i] = (float) ((Math.tanh(in[i] / strongest * amount + 0.12) - middle) / most);
        return highPass(out, 30);
    }

    /** An echo inside a tube: makes a voice sound like it comes out of a machine. */
    static float[] tube(float[] in, double milliseconds, double again, double loud) {
        int delay = samples(milliseconds / 1000);
        float[] echo = new float[in.length + delay * 12], out = Arrays.copyOf(in, in.length + delay * 12);
        for (int i = 0; i < echo.length; i++) {
            float dry = i < in.length ? in[i] : 0;
            echo[i] = dry + (i >= delay ? (float) (echo[i - delay] * again) : 0);
            out[i] = (float) (dry * (1 - loud) + echo[i] * loud);
        }
        return out;
    }

    // ---- Voice ----

    /** How deep a voice is, every hundredth of a second. 0 where there's no tone, like in an "s". */
    static double[] pitch(float[] in, double lowest, double highest) {
        int less = 5; // enough samples for the low tones of a voice, and much less work
        float[] smooth = lowPass(lowPass(in, 900), 1400), low = new float[in.length / less];
        for (int i = 0; i < low.length; i++) low[i] = smooth[i * less];
        double rate = RATE / (double) less;
        int window = (int) (0.045 * rate);
        double[] out = new double[in.length / (RATE / 100) + 1];
        for (int f = 0; f < out.length; f++) {
            int from = (int) (f * rate / 100) - window / 2;
            double most = 0, power = 1e-7;
            for (int i = 0; i < window; i++) power += square(low, from + i);
            if (power / window < 1e-5) continue;
            int best = 0;
            for (int lag = (int) (rate / highest); lag < rate / lowest; lag++) {
                double same = 0, other = 1e-7;
                for (int i = Math.max(0, -from); i < window && from + i + lag < low.length; i++) {
                    float now = low[from + i], later = low[from + i + lag];
                    same += now * later;
                    other += later * later;
                }
                double fit = same / Math.sqrt(power * other) - lag * 0.0002; // the shortest lag that fits is the right one
                if (fit > most) {
                    most = fit;
                    best = lag;
                }
            }
            if (most > 0.45) out[f] = rate / best;
        }
        return out;
    }

    private static double square(float[] in, int at) {
        return at < 0 || at >= in.length ? 0 : in[at] * in[at];
    }

    /**
     * A growl: every second (and third) swing of the voice gets weaker, which is what happens in a throat that growls.
     *
     * @param depth 0 to 1
     */
    static float[] growled(float[] in, double depth, int seed) {
        double[] pitch = pitch(in, 40, 260);
        Random random = new Random(seed);
        float[] out = new float[in.length];
        double half = 0, third = 0, tone = 0, wobble = 0, strong = 0;
        for (int i = 0; i < in.length; i++) {
            double now = pitch[Math.min(pitch.length - 1, i / (RATE / 100))];
            if (now > 0) tone = tone == 0 ? now : tone + (now - tone) * 0.002;
            strong += ((now > 0 ? 1 : 0.25) - strong) * 0.001;
            if (i % 400 == 0) wobble = random.nextGaussian() * 0.06;
            double speed = (tone == 0 ? 70 : tone) * (1 + wobble) / RATE;
            half += speed / 2;
            third += speed / 3;
            double weak = 0.65 * (0.5 - 0.5 * Math.cos(2 * Math.PI * half)) + 0.35 * (0.5 - 0.5 * Math.cos(2 * Math.PI * third));
            out[i] = (float) (in[i] * (1 - depth * strong * weak));
        }
        return out;
    }

    /** The same words with breath instead of a voice. */
    static float[] whispered(float[] in, int seed) {
        int order = 30, window = samples(0.028), step = window / 4;
        float[] sharp = new float[in.length], out = new float[in.length + window];
        for (int i = 1; i < in.length; i++) sharp[i] = in[i] - 0.94f * in[i - 1];
        Random random = new Random(seed);
        float[] breath = new float[in.length + window];
        for (int i = 0; i < breath.length; i++) breath[i] = (float) random.nextGaussian();
        for (int from = 0; from + window < in.length; from += step) {
            double[] piece = new double[window], same = new double[order + 1];
            for (int i = 0; i < window; i++) piece[i] = sharp[from + i] * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / window));
            for (int lag = 0; lag <= order; lag++) for (int i = lag; i < window; i++) same[lag] += piece[i] * piece[i - lag];
            if (same[0] < 1e-6) continue;
            same[0] *= 1.0001;
            double[] shape = new double[order + 1], old = new double[order + 1]; // Levinson and Durbin: the shape of the mouth
            double error = same[0];
            for (int i = 1; i <= order; i++) {
                double sum = same[i];
                for (int j = 1; j < i; j++) sum -= shape[j] * same[i - j];
                double reflect = sum / error;
                System.arraycopy(shape, 0, old, 0, order + 1);
                shape[i] = reflect;
                for (int j = 1; j < i; j++) shape[j] = old[j] - reflect * old[i - j];
                error *= 1 - reflect * reflect;
            }
            double loud = Math.sqrt(Math.max(0, error) / window);
            double[] result = new double[window];
            for (int i = 0; i < window; i++) {
                double value = breath[from + i] * loud;
                for (int j = 1; j <= order && j <= i; j++) value += shape[j] * result[i - j];
                result[i] = value;
                out[from + i] += (float) (value * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / window)));
            }
        }
        for (int i = 1; i < out.length; i++) out[i] += 0.7f * out[i - 1];
        return fitted(out, in.length);
    }

    // ---- Room ----

    /**
     * An echo in a room.
     *
     * @param seconds until it's almost gone
     * @param bright  how high the echo can sound, in hertz
     */
    static float[] hall(double seconds, double bright, double before, int seed) {
        return ROOMS.computeIfAbsent(seconds + " " + bright + " " + before + " " + seed, key -> emptyHall(seconds, bright, before, seed));
    }

    private static final java.util.Map<String, float[]> ROOMS = new java.util.concurrent.ConcurrentHashMap<>();

    private static float[] emptyHall(double seconds, double bright, double before, int seed) {
        Random random = new Random(seed);
        float[] room = new float[samples(seconds + before)];
        for (int i = samples(before); i < room.length; i++) {
            double part = (i - samples(before)) / (seconds * RATE);
            room[i] = (float) (random.nextGaussian() * Math.exp(-6.2 * part) * Math.min(1, part * 60));
        }
        return normal(highPass(lowPass(room, bright), 160));
    }

    /** The echo inside something made of steel: tones that don't fit together. */
    static float[] steel(double seconds, int seed) {
        return ROOMS.computeIfAbsent("steel " + seconds + " " + seed, key -> emptySteel(seconds, seed));
    }

    private static float[] emptySteel(double seconds, int seed) {
        Random random = new Random(seed);
        float[] room = new float[samples(seconds)];
        for (double hertz : new double[]{97, 163, 211, 304, 389, 517, 688, 911, 1213, 1607, 2140, 2830}) {
            double phase = random.nextDouble() * 6.28, fade = 5 + hertz / 260;
            for (int i = 0; i < room.length; i++) {
                double t = i / (double) RATE;
                room[i] += (float) (Math.sin(2 * Math.PI * hertz * t + phase) * Math.exp(-fade * t / seconds) * Math.min(1, t * 300));
            }
        }
        return normal(room);
    }

    private static float[] normal(float[] room) {
        double power = 1e-9;
        for (float value : room) power += value * value;
        return louder(room, 1 / Math.sqrt(power));
    }

    /** An echo that steps back while there's something to understand, and comes out in the pauses and at the end. */
    static float[] echoed(float[] in, float[] room, double loud) {
        int length = in.length + room.length, size = Integer.highestOneBit(length - 1) * 2;
        double[] ar = new double[size], ai = new double[size], br = new double[size], bi = new double[size];
        for (int i = 0; i < in.length; i++) ar[i] = in[i];
        for (int i = 0; i < room.length; i++) br[i] = room[i];
        fourier(ar, ai, false);
        fourier(br, bi, false);
        for (int i = 0; i < size; i++) {
            double r = ar[i] * br[i] - ai[i] * bi[i];
            ai[i] = ar[i] * bi[i] + ai[i] * br[i];
            ar[i] = r;
        }
        fourier(ar, ai, true);
        float[] out = new float[length];
        double level = 0, loudest = peak(in) + 1e-9;
        for (int i = 0; i < length; i++) {
            double dry = i < in.length ? in[i] : 0, now = Math.abs(dry) / loudest;
            level += (now - level) * (now > level ? 0.006 : 0.00012);
            out[i] = (float) (dry + ar[i] / size * loud * (1 - 0.8 * Math.min(1, level / 0.3)));
        }
        return out;
    }

    private static final java.util.Map<Integer, double[][]> TURNS = new java.util.concurrent.ConcurrentHashMap<>();

    static void fourier(double[] r, double[] i, boolean back) {
        int n = r.length;
        for (int a = 1, b = 0; a < n; a++) {
            int bit = n >> 1;
            for (; (b & bit) != 0; bit >>= 1) b ^= bit;
            b ^= bit;
            if (a < b) {
                double t = r[a]; r[a] = r[b]; r[b] = t;
                t = i[a]; i[a] = i[b]; i[b] = t;
            }
        }
        for (int size = 2; size <= n; size *= 2) {
            double angle = (back ? 2 : -2) * Math.PI / size;
            double[][] turn = TURNS.computeIfAbsent(back ? -size : size, key -> {
                double[][] table = new double[2][Math.abs(key) / 2];
                for (int k = 0; k < table[0].length; k++) { table[0][k] = Math.cos(angle * k); table[1][k] = Math.sin(angle * k); }
                return table;
            });
            double[] cos = turn[0], sin = turn[1];
            for (int from = 0; from < n; from += size) for (int k = 0; k < size / 2; k++) {
                int a = from + k, b = a + size / 2;
                double x = r[b] * cos[k] - i[b] * sin[k], y = r[b] * sin[k] + i[b] * cos[k];
                r[b] = r[a] - x; i[b] = i[a] - y;
                r[a] += x; i[a] += y;
            }
        }
    }

    // ---- Loudness ----

    static double peak(float[] in) {
        double most = 0;
        for (float value : in) most = Math.max(most, Math.abs(value));
        return most;
    }

    /** Turns single loud moments down before they come, so nothing is louder than this. */
    static float[] limited(float[] in, double most) {
        int block = samples(0.002);
        float[] out = new float[in.length], blocks = new float[in.length / block + 4];
        for (int i = 0; i < in.length; i++) blocks[i / block] = Math.max(blocks[i / block], Math.abs(in[i]));
        double gain = 1;
        for (int i = 0; i < in.length; i++) {
            double next = Math.max(blocks[i / block], Math.max(blocks[i / block + 1], blocks[i / block + 2])); // looks ahead
            double wanted = next > most ? most / next : 1;
            gain += (wanted - gain) * (wanted < gain ? 0.06 : 0.0008);
            out[i] = (float) Math.clamp(in[i] * gain, -most, most);
        }
        return out;
    }
}
