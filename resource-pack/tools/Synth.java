import java.util.Random;

/** Sounds that can't be recorded: thumps of something huge, wind, sparks, a heart as large as a door. All made from nothing. */
final class Synth {

    private static final int RATE = Wave.RATE;

    private Synth() {
    }

    /**
     * Something very heavy lands: a deep tone that falls fast.
     *
     * @param deep  where the tone ends, in hertz
     * @param punch how much higher it starts
     */
    static float[] thump(double seconds, double deep, double punch, int seed) {
        float[] out = new float[Wave.samples(seconds)], click = Wave.lowPass(Throat.noise(seconds, seed), 1300);
        double phase = 0;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) RATE, part = i / (double) out.length;
            phase += deep * (1 + punch * Math.exp(-t * 28)) / RATE;
            double loud = Math.min(1, t * 500) * Math.exp(-3.6 * part) * (1 - part);
            // Bent a little, so small speakers have something to play too
            out[i] = (float) (Math.tanh(2.2 * Math.sin(2 * Math.PI * phase)) * loud + click[i] * 1.6 * Math.exp(-t * 80));
        }
        return out;
    }

    /** An explosion: a thump, and noise that gets darker as it fades. */
    static float[] boom(double seconds, double deep, double bright, int seed) {
        float[] out = new float[Wave.samples(seconds)], air = Throat.noise(seconds, seed);
        double one = 0, two = 0;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) RATE, part = i / (double) out.length;
            double cut = 1 - Math.exp(-2 * Math.PI * (70 + bright * Math.exp(-part * 7)) / RATE);
            one += (air[i] - one) * cut;
            two += (one - two) * cut;
            out[i] = (float) (two * 5 * Math.min(1, t * 700) * Math.exp(-4.5 * part) * (1 - part));
        }
        return Wave.mixed(out, thump(Math.min(seconds, 0.9), deep, 2.5, seed + 1), 0.8, 0);
    }

    /** The ground shakes. */
    static float[] rumble(double seconds, double tone, int seed) {
        float[] out = Wave.lowPass(Wave.lowPass(Throat.noise(seconds, seed), tone), tone * 1.6);
        Throat.Drift drift = new Throat.Drift(new Random(seed + 1), 9);
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length;
            out[i] *= (float) (6 * Math.max(0.15, 0.75 + 0.5 * drift.next()) * Math.min(1, part * 7) * Math.min(1, (1 - part) * 2.4));
        }
        return Wave.driven(out, 1.4);
    }

    /** Something large flies past. */
    static float[] whoosh(double seconds, Wave.Curve tone, double narrow, double peak, int seed) {
        float[] out = band(Throat.noise(seconds, seed), tone, narrow);
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length, near = part < peak ? part / peak : (1 - part) / (1 - peak);
            out[i] *= (float) (near * near * (3 - 2 * near));
        }
        return out;
    }

    static float[] wind(double seconds, double tone, int seed) {
        Throat.Drift one = new Throat.Drift(new Random(seed + 1), 1.3), two = new Throat.Drift(new Random(seed + 2), 2.1);
        int length = Wave.samples(seconds);
        double[] a = new double[length], b = new double[length];
        for (int i = 0; i < length; i++) {
            a[i] = Math.pow(1.35, one.next());
            b[i] = Math.pow(1.4, two.next());
        }
        float[] out = band(Throat.noise(seconds, seed), part -> tone * a[at(part, length)], 7);
        float[] high = band(Throat.noise(seconds, seed + 3), part -> tone * 2.3 * b[at(part, length)], 9);
        for (int i = 0; i < length; i++) {
            double part = i / (double) length;
            out[i] = (float) ((out[i] * Math.min(1.6, a[i]) + high[i] * 0.45 * b[i]) * Math.min(1, part * 4) * Math.min(1, (1 - part) * 3));
        }
        return out;
    }

    private static int at(double part, int length) {
        return Math.clamp((int) (part * length), 0, length - 1);
    }

    /** Current in a thick cable. */
    static float[] hum(double seconds, Wave.Curve tone, int seed) {
        float[] out = new float[Wave.samples(seconds)];
        Throat.Drift drift = new Throat.Drift(new Random(seed), 14);
        double phase = 0;
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length;
            phase += tone.at(part) / RATE;
            double value = 0;
            for (int k = 1; k <= 18; k++) value += Math.sin(2 * Math.PI * phase * k + k * k) / Math.pow(k, 0.8);
            double flicker = 0.7 + 0.3 * Math.abs(Math.sin(Math.PI * phase * 0.5)) + 0.25 * drift.next();
            out[i] = (float) (value * 0.16 * flicker * Math.min(1, part * 12) * Math.min(1, (1 - part) * 5));
        }
        return out;
    }

    /** Sparks jump over. */
    static float[] zap(double seconds, double each, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)], air = Wave.highPass(Throat.noise(seconds, seed + 1), 1700);
        double loud = 0, fade = 0.99;
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length, t = i / (double) RATE;
            if (random.nextDouble() < each * (1.4 - part) / RATE) {
                loud = 0.4 + random.nextDouble();
                fade = Math.exp(-1 / (RATE * (0.0015 + 0.009 * random.nextDouble())));
            }
            loud *= fade;
            double buzz = Math.sin(2 * Math.PI * 118 * t) > 0 ? 1 : 0.35;
            out[i] = (float) (air[i] * 3 * loud * buzz * Math.min(1, (1 - part) * 4));
        }
        return out;
    }

    /** Glass that sings. More than one: they come one after another, each with its own tone. */
    static float[] chime(double seconds, double tone, int count, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)];
        for (int n = 0; n < count; n++) {
            double from = n == 0 ? 0 : random.nextDouble() * seconds * 0.6, own = n == 0 ? tone : tone * (0.8 + 1.5 * random.nextDouble());
            float[] one = Throat.struck(seconds - from, new double[]{own, own * 2.76, own * 5.4, own * 1.004}, 3.2 / seconds, 0.05, seed + n);
            out = Wave.mixed(out, Wave.fitted(one, out.length - Wave.samples(from)), count == 1 ? 1 : 0.5 + random.nextDouble() * 0.5, from);
        }
        return Wave.fitted(out, Wave.samples(seconds));
    }

    /** Something charges up. It's loudest at the end. */
    static float[] riser(double seconds, Wave.Curve tone, double air, int seed) {
        float[] out = new float[Wave.samples(seconds)], noise = band(Throat.noise(seconds, seed), part -> tone.at(part) * 3, 2);
        double phase = 0, other = 0;
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length, t = i / (double) RATE;
            double hertz = tone.at(part) * (1 + 0.012 * Math.sin(2 * Math.PI * (5 + 9 * part) * t));
            phase += hertz / RATE;
            other += hertz * 1.007 / RATE;
            double value = 0.5 * Math.sin(2 * Math.PI * phase) + 0.5 * Math.sin(2 * Math.PI * other) + 0.25 * Math.sin(4 * Math.PI * phase) + 0.12 * Math.sin(6 * Math.PI * other);
            out[i] = (float) ((value * 0.5 + noise[i] * air) * Math.pow(part, 1.6) * Math.min(1, (1 - part) * 40));
        }
        return out;
    }

    /** Two beats: the second one is softer. */
    static float[] heart(double deep, int seed) {
        return Wave.mixed(thump(0.3, deep, 1.6, seed), thump(0.34, deep * 0.86, 1.3, seed + 1), 0.62, 0.23);
    }

    /** A dark tone that something bad hides behind. */
    static float[] drone(double seconds, Wave.Curve tone, double bright, int seed) {
        float[] out = new float[Wave.samples(seconds)];
        double[] apart = {1, 1.006, 0.994, 1.498, 2.004}, loud = {1, 0.8, 0.8, 0.4, 0.3};
        for (int n = 0; n < apart.length; n++) {
            Throat.Drift drift = new Throat.Drift(new Random(seed + n), 3);
            double phase = n * 0.37;
            for (int i = 0; i < out.length; i++) {
                phase += tone.at(i / (double) out.length) * apart[n] * (1 + 0.003 * drift.next()) / RATE;
                phase -= Math.floor(phase);
                out[i] += (float) ((phase * 2 - 1) * 0.2 * loud[n]);
            }
        }
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length;
            out[i] *= (float) (Math.min(1, part * 5) * Math.min(1, (1 - part) * 3));
        }
        return Wave.lowPass(Wave.lowPass(out, bright), bright * 1.3);
    }

    /** A war horn, cut from the horn of an animal. The harder it's blown, the brighter it gets. */
    static float[] horn(double seconds, Wave.Curve tone, int seed) {
        float[] out = new float[Wave.samples(seconds)], air = Wave.lowPass(Throat.noise(seconds, seed), 2200);
        Throat.Drift drift = new Throat.Drift(new Random(seed + 1), 6);
        double phase = 0;
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length, t = i / (double) RATE;
            double blown = Math.min(1, t * 9) * Math.min(1, (1 - part) * 5) * (0.92 + 0.08 * drift.next());
            double hertz = tone.at(part) * (1 - 0.06 * Math.exp(-t * 16) + 0.004 * drift.next());
            phase += hertz / RATE;
            double value = 0;
            for (int k = 1; k <= 16; k++) {
                double body = 0.25 + 1.6 / (1 + Math.pow((k * hertz - 480) / 300, 2)); // the horn itself rings around there
                value += body * Math.sin(2 * Math.PI * phase * k + k * 0.6) / Math.pow(k, 0.55) * Math.exp(-k * (1.35 - blown) * 0.42);
            }
            out[i] = (float) ((value * 0.3 + air[i] * 0.25) * blown);
        }
        return Wave.driven(out, 1.5);
    }

    /** Only the part of a sound around a tone that moves. */
    private static float[] band(float[] in, Wave.Curve tone, double narrow) {
        float[] out = new float[in.length];
        double low = 0, band = 0, damp = 1 / Math.max(0.5, narrow);
        for (int i = 0; i < in.length; i++) {
            // Twice per sample: it would become unstable at high tones otherwise
            double f = 2 * Math.sin(Math.PI * Math.min(9000, tone.at(i / (double) in.length)) / RATE / 2);
            for (int k = 0; k < 2; k++) {
                low += f * band;
                double high = in[i] - low - damp * band;
                band += f * high;
            }
            out[i] = (float) (band * damp * 2.2);
        }
        return out;
    }
}
