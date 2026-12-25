import java.util.Random;

/** Sounds that nobody has to say: roars, grunts, snorts, breath, steel and ice, made from nothing. */
final class Throat {

    private static final int RATE = Wave.RATE;

    private Throat() {
    }

    /** Smooth random movement around 0. */
    static final class Drift {
        private final Random random;
        private final double speed;
        private double from, to, part;

        Drift(Random random, double hertz) {
            this.random = random;
            this.speed = hertz / RATE;
            this.to = random.nextGaussian();
        }

        double next() {
            part += speed;
            if (part >= 1) {
                part -= 1;
                from = to;
                to = random.nextGaussian();
            }
            double s = part * part * (3 - 2 * part);
            return from + (to - from) * s;
        }
    }

    /**
     * An animal's throat: folds that open and close, breath between them, and a mouth in front of it.
     *
     * @param tone  how fast the folds swing, in hertz, along the sound
     * @param open  how far the mouth is open, 0 to 1, along the sound
     * @param loud  along the sound
     * @param large 1 = a person, 0.5 = twice as large
     * @param rough 0 = a clean howl, 1 = a growl
     * @param air   how much breath is in it
     */
    static float[] cry(double seconds, Wave.Curve tone, Wave.Curve open, Wave.Curve loud, double large, double rough, double air, int seed) {
        int length = Wave.samples(seconds);
        float[] all = new float[length];
        Random random = new Random(seed);
        double[][] voices = {{1, 1}, {0.5 + random.nextDouble() * 0.01, 0.55 * rough}, {1.496, 0.3}, {0.752, 0.4 * rough}};
        for (double[] voice : voices) {
            if (voice[1] < 0.02) continue;
            Drift slow = new Drift(random, 5), fast = new Drift(random, 38), harsh = new Drift(random, 52), breath = new Drift(random, 9);
            double phase = random.nextDouble(), strong = 1, weak = 1, old = 0;
            int swing = 0;
            for (int i = 0; i < length; i++) {
                double part = i / (double) length;
                double hertz = tone.at(part) * voice[0] * (1 + slow.next() * 0.025 + fast.next() * 0.035 * rough);
                phase += hertz / RATE;
                if (phase >= 1) {
                    phase -= 1;
                    swing++;
                    strong = 1 + random.nextGaussian() * 0.16 * (0.3 + rough);
                    weak = swing % 2 == 0 ? 1 : 1 - 0.45 * rough; // every second swing is weaker
                }
                // Opens slowly and snaps shut: the snap is what makes it bright
                double flow = phase < 0.52 ? Math.pow(Math.sin(Math.PI / 2 * phase / 0.52), 2) : phase < 0.6 ? Math.cos(Math.PI / 2 * (phase - 0.52) / 0.08) : 0;
                double folds = (flow - old) * 5 * (90 / Math.max(40, hertz));
                old = flow;
                double throb = 1 - 0.55 * rough * Math.clamp(0.5 + 0.7 * harsh.next(), 0, 1);
                double noise = random.nextGaussian() * air * (0.05 + 0.13 * flow) * (1 + 0.3 * breath.next());
                all[i] += (float) ((folds + noise) * strong * weak * throb * loud.at(part) * voice[1]);
            }
        }
        // The mouth: five tones that ring, higher the wider it's open
        float[] out = new float[length];
        double[][] mouth = {{270, 760, 1.0, 5}, {760, 1250, 0.75, 7}, {2100, 2500, 0.42, 9}, {3100, 3400, 0.26, 10}, {4100, 4400, 0.14, 11}};
        for (double[] ring : mouth) {
            double y1 = 0, y2 = 0;
            for (int i = 0; i < length; i++) {
                double wide = open.at(i / (double) length), hertz = (ring[0] + (ring[1] - ring[0]) * wide) * large;
                double w = 2 * Math.PI * hertz / RATE, radius = Math.exp(-Math.PI * hertz / ring[3] / RATE - 0.002);
                double y = all[i] * (1 - radius) * 4 * Math.sin(w) + 2 * radius * Math.cos(w) * y1 - radius * radius * y2;
                y2 = y1;
                y1 = y;
                out[i] += (float) (y * ring[2]);
            }
        }
        for (int i = 0; i < length; i++) out[i] += all[i] * 0.05f;
        return out;
    }

    /**
     * "Chop!" A t that turns into sh, an open o, and lips that close. Then through something with tusks.
     *
     * @param seconds how long the o is
     * @param large   1 = a person, less is larger
     */
    static float[] chop(double seconds, Wave.Curve tone, double large, double rough, int seed) {
        double sharp = 0.125;
        float[] air = noise(sharp, seed);
        float[] hiss = Wave.mixed(Wave.filtered(air, Wave.Kind.BAND, 2700 * large, 2.2, 0), Wave.filtered(air, Wave.Kind.BAND, 4300 * large, 2, 0), 0.8, 0);
        hiss = Wave.mixed(hiss, Wave.filtered(noise(sharp, seed + 1), Wave.Kind.BAND, 1900 * large, 3, 0), 0.4, 0);
        hiss = Wave.shaped(Wave.highPass(hiss, 1400), Wave.curve(0, 0, 0.02, 2, 0.1, 0.8, 0.5, 1, 0.85, 0.6, 1, 0));

        // The tones that ring in the mouth slide from the sh into the o, and down again when the lips close
        double opened = Math.min(0.4, 0.05 / seconds), closing = 1 - Math.min(0.3, 0.035 / seconds);
        Wave.Curve[] mouth = {
                Wave.curve(0, 380, opened, 740, closing, 720, 1, 480), Wave.curve(0, 1720, opened, 1180, closing, 1080, 1, 880),
                Wave.curve(0, 2450, opened, 2480, closing, 2420, 1, 2250), part -> 3400, part -> 4300};
        double[] narrow = {80, 95, 130, 180, 250}, loud = {1, 0.75, 0.38, 0.22, 0.12};
        float[] folds = folds(seconds, tone, rough, seed + 2), open = new float[folds.length];
        for (int n = 0; n < mouth.length; n++) {
            double y1 = 0, y2 = 0, radius = Math.exp(-Math.PI * narrow[n] / RATE);
            for (int i = 0; i < folds.length; i++) {
                double w = 2 * Math.PI * mouth[n].at(i / (double) folds.length) * large / RATE;
                double y = folds[i] * (1 - radius) * 2 * Math.sin(w) + 2 * radius * Math.cos(w) * y1 - radius * radius * y2;
                y2 = y1;
                y1 = y;
                open[i] += (float) (y * loud[n]);
            }
        }
        open = Wave.shaped(open, Wave.curve(0, 0.35, 0.12, 1, 0.6, 0.9, closing, 0.6, 1, 0));
        float[] puff = Wave.mixed(Wave.filtered(noise(0.06, seed + 3), Wave.Kind.BAND, 900 * large, 1, 0), noise(0.06, seed + 4), 0.12, 0);
        puff = Wave.shaped(puff, Wave.curve(0, 0, 0.03, 1.4, 0.18, 0.5, 0.5, 0.2, 1, 0));

        double strong = Wave.peak(open);
        float[] word = Wave.mixed(Wave.louder(hiss, 0.7 * strong / Wave.peak(hiss)), open, 1, sharp - 0.012);
        word = Wave.mixed(word, puff, 0.3 * strong / Wave.peak(puff), sharp + seconds + 0.055);
        return tusked(Wave.louder(word, 0.5 / Wave.peak(word)), seed);
    }

    /** The folds of a throat: slowly open, quickly shut. */
    private static float[] folds(double seconds, Wave.Curve tone, double rough, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)];
        Drift slow = new Drift(random, 6), fast = new Drift(random, 45);
        double phase = 0, old = 0, strong = 1;
        int swing = 0;
        for (int i = 0; i < out.length; i++) {
            double hertz = tone.at(i / (double) out.length) * (1 + 0.015 * slow.next() + 0.03 * rough * fast.next());
            phase += hertz / RATE;
            if (phase >= 1) {
                phase -= 1;
                strong = (1 + random.nextGaussian() * 0.12 * rough) * (++swing % 2 == 0 ? 1 : 1 - 0.35 * rough);
            }
            double flow = phase < 0.45 ? Math.pow(Math.sin(Math.PI / 2 * phase / 0.45), 2) : phase < 0.55 ? Math.cos(Math.PI / 2 * (phase - 0.45) / 0.1) : 0;
            out[i] = (float) (((flow - old) * 6 * (110 / hertz) + random.nextGaussian() * (0.02 + 0.06 * flow)) * strong);
            old = flow;
        }
        return out;
    }

    /** What a voice becomes in the throat of a boar: a growl, and a second one, twice as deep. */
    static float[] tusked(float[] voice, int seed) {
        float[] deep = Wave.lowPass(Wave.growled(Wave.shifted(voice, -12), 0.9, seed + 1), 600);
        float[] all = Wave.mixed(Wave.growled(voice, 1, seed), deep, 0.55, 0);
        all = Wave.driven(Wave.boost(Wave.mixed(all, voice, 0.6, 0), 1500, 0.8, 4), 2.6);
        return Wave.lowPass(Wave.boost(Wave.bass(all, 130, 3), 2500, 0.9, 6), 8500);
    }

    static float[] noise(double seconds, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)];
        for (int i = 0; i < out.length; i++) out[i] = (float) random.nextGaussian() * 0.3f;
        return out;
    }

    /** Air through the nose of something big, with the nostrils fluttering. */
    static float[] snort(double seconds, double large, int seed) {
        float[] air = noise(seconds, seed), out = new float[air.length];
        Drift drift = new Drift(new Random(seed + 1), 30);
        for (int i = 0; i < air.length; i++) {
            double part = i / (double) air.length, t = i / (double) RATE;
            double flutter = 0.55 + 0.45 * Math.sin(2 * Math.PI * 27 * t + drift.next() * 1.4);
            air[i] *= (float) (Math.min(1, part * 14) * Math.pow(1 - part, 1.4) * flutter);
        }
        for (double[] ring : new double[][]{{420, 3, 1}, {980, 4, 0.8}, {1900, 4, 0.4}, {3000, 3, 0.2}}) {
            float[] tone = Wave.filtered(air, Wave.Kind.BAND, ring[0] * large, ring[1], 0);
            for (int i = 0; i < out.length; i++) out[i] += (float) (tone[i] * ring[2]);
        }
        return out;
    }

    /** Breathing in or out. */
    static float[] breath(double seconds, boolean in, double large, int seed) {
        float[] air = noise(seconds, seed);
        double from = in ? 500 : 1500, to = in ? 1900 : 600;
        float[] out = new float[air.length];
        double low = 0, band = 0;
        for (int i = 0; i < air.length; i++) { // a filter that moves along
            double part = i / (double) air.length, f = 2 * Math.sin(Math.PI * (from + (to - from) * part) * large / RATE);
            low += f * band;
            double high = air[i] - low - 0.5 * band;
            band += f * high;
            double loud = in ? Math.pow(part, 1.3) * Math.min(1, (1 - part) * 14) : Math.min(1, part * 9) * Math.pow(1 - part, 1.2);
            out[i] = (float) (band * loud);
        }
        return out;
    }

    /** Something hard gets hit and rings. */
    static float[] struck(double seconds, double[] tones, double fade, double click, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)];
        for (int n = 0; n < tones.length; n++) {
            double hertz = tones[n] * (1 + random.nextGaussian() * 0.012), phase = random.nextDouble() * 6.28, loud = 1 / (1 + n * 0.45), decay = fade * (1 + n * 0.5);
            for (int i = 0; i < out.length; i++) {
                double t = i / (double) RATE;
                out[i] += (float) (Math.sin(2 * Math.PI * hertz * t + phase) * Math.exp(-decay * t) * loud * 0.4);
            }
        }
        for (int i = 0; i < Math.min(out.length, Wave.samples(0.05)); i++) out[i] += (float) (random.nextGaussian() * click * Math.exp(-i / (RATE * 0.006)));
        return Wave.faded(out, 0.0005, 0.02);
    }

    static float[] clang(double seconds, double deep, int seed) {
        return struck(seconds, new double[]{143 * deep, 251 * deep, 402 * deep, 587 * deep, 893 * deep, 1330 * deep, 1978 * deep, 2901 * deep}, 5.5, 0.9, seed);
    }

    /** Ice that breaks: many small cracks, more and more or less and less. */
    static float[] cracks(double seconds, int count, boolean calming, int seed) {
        Random random = new Random(seed);
        float[] out = new float[Wave.samples(seconds)];
        for (int n = 0; n < count; n++) {
            double at = calming ? Math.pow(random.nextDouble(), 2.2) : random.nextDouble(), size = 0.3 + random.nextDouble();
            double pitch = 1500 + random.nextDouble() * 3500;
            float[] crack = struck(0.03 + 0.06 * random.nextDouble(), new double[]{pitch, pitch * 1.57, pitch * 2.31, pitch * 0.43}, 60 / size, 1.6, seed * 31 + n);
            int from = (int) (at * Math.max(0, out.length - crack.length));
            for (int i = 0; i < crack.length; i++) out[from + i] += (float) (crack[i] * size * 0.6);
        }
        return out;
    }

    /** Two fingers in the mouth: a whistle that carries across a valley. */
    static float[] whistle(double seconds, Wave.Curve hertz, Wave.Curve loud, int seed) {
        float[] out = new float[Wave.samples(seconds)], air = Wave.filtered(noise(seconds, seed), Wave.Kind.BAND, 2600, 3, 0);
        Drift drift = new Drift(new Random(seed), 7);
        double phase = 0;
        for (int i = 0; i < out.length; i++) {
            double part = i / (double) out.length;
            phase += hertz.at(part) * (1 + drift.next() * 0.004) / RATE;
            out[i] = (float) ((Math.sin(2 * Math.PI * phase) * 0.5 + Math.sin(4 * Math.PI * phase) * 0.07 + air[i] * 0.5) * loud.at(part));
        }
        return out;
    }
}
