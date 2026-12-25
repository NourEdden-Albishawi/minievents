import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.Random;

/**
 * Paints one side of one box of a boss model. Every material has its own surface: plates have seams, rivets and
 * scratches, fur has tufts, cloth has folds, ice has facets. Like Sprite, it only decides about light, and the
 * material's palette turns that into a few clean tones.
 */
final class Skin {

    /** The materials a .rig file can use. "glow" isn't one of them: it's grey, and the game colors it. */
    static final Map<String, Palette> MATERIALS = Map.ofEntries(
            Map.entry("plate", Palette.TITANIUM),
            Map.entry("dark", Palette.DARK),
            Map.entry("gold", Palette.of("2a1706 4d3410 80591c b0822b d6a946 f3d482 fff4cc")),
            Map.entry("bone", Palette.of("2a2620 50483a 857b67 b5ab94 dbd3be f3eee0 ffffff")),
            Map.entry("ice", Palette.ICE),
            Map.entry("steel", Palette.of("0a101c 162032 26364e 3b5272 5c7a9e 8fb2d0 d6ecf8")),
            Map.entry("cloth", Palette.CLOTH),
            Map.entry("flesh", Palette.PIG),
            Map.entry("rot", Palette.of("10160c 1f2a18 35452a 50643d 6f8653 97ab78 c9d6ac")),
            Map.entry("crimson", Palette.of("160203 330609 5c0c13 8a1620 b62a2e dd5a52 f7a898")),
            Map.entry("nether", Palette.of("0a080c 17131a 2a242e 423a48 5f5567 887c93 c4b9cc")),
            Map.entry("leather", Palette.of("160b05 2f1a0d 4e301a 70482a 946740 bc8f61 e6c497")),
            Map.entry("wood", Palette.of("140c06 2c1c10 4a311d 6a4a2e 8c6843 b59066 dfc49c")),
            Map.entry("hide", Palette.of("111012 232124 3a373a 555154 736e70 968f8f c2bbb8")),
            Map.entry("fur", Palette.of("150d08 2b1e15 463224 644a36 866951 ad8d70 d8bd9e")),
            Map.entry("greyfur", Palette.of("121113 252326 3e3b3e 5b5759 7b7677 a19b9a d0cac6")),
            Map.entry("skin", Palette.of("1f2425 454d4e 6b7575 8f9998 b0b8b5 cfd5d0 edf0ec")),
            Map.entry("green", Palette.of("0a150d 16301f 244a2f 36683f 4f8a57 7db084 b6d8b8")),
            Map.entry("iron", Palette.of("0e1013 23272c 3d434a 5b636b 7d8790 a6b0b8 dbe2e7")),
            Map.entry("rust", Palette.of("170c07 331a10 5a2f1c 824a2b a96a3c cd955c efc794")));

    private interface Spot { double at(int x, int y); }

    private final int w, h, seed;
    private final String face;
    private final Palette[] colors;
    private final float[] light;
    private final Random random;

    private Skin(int w, int h, String face, Palette colors, int seed) {
        this.w = w;
        this.h = h;
        this.seed = seed;
        this.face = face;
        this.random = new Random(seed);
        this.colors = new Palette[w * h];
        java.util.Arrays.fill(this.colors, colors);
        this.light = new float[w * h];
    }

    /**
     * @param detail special features of this box, from the .rig file, or ""
     * @param shade  how much light doesn't reach each pixel, 0 to 1
     */
    static void paint(BufferedImage image, int left, int top, int w, int h, String face, String material, String detail, float[] shade, int seed) {
        Skin skin = new Skin(w, h, face, MATERIALS.get(material), seed);
        skin.surface(material, detail);
        if (!detail.isEmpty()) skin.feature(detail);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            float light = skin.light[i] - 0.5f * shade[i] * (0.35f + skin.light[i]) - (face.equals("down") ? 0.08f : 0);
            image.setRGB(left + x, top + y, 0xFF000000 | skin.colors[i].at(light));
        }
    }

    private void surface(String material, String detail) {
        switch (material) {
            case "plate" -> metal(0.56, 0, null);
            case "steel" -> {
                metal(0.5, 0, null);
                frost(0.62);
            }
            case "iron" -> metal(0.5, 0.36, MATERIALS.get("rust"));
            case "nether" -> metal(0.46, 0, null);
            case "rust" -> rust();
            case "dark" -> frame();
            case "gold" -> gold();
            case "bone" -> bone();
            case "ice" -> ice();
            case "cloth" -> cloth(Palette.ICE, detail);
            case "crimson" -> cloth(MATERIALS.get("gold"), detail);
            case "green" -> cloth(MATERIALS.get("gold"), detail);
            case "leather" -> leather();
            case "wood" -> wood();
            case "flesh" -> flesh(MATERIALS.get("rot"), 0.7);
            case "rot" -> flesh(MATERIALS.get("crimson"), 0.74);
            case "skin" -> flesh(MATERIALS.get("rot"), 2);
            case "hide" -> hide();
            default -> fur();
        }
    }

    // ---- Small tools ----

    private void set(Spot spot) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) light[y * w + x] = (float) spot.at(x, y);
    }

    private void add(Spot spot) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) light[y * w + x] += (float) spot.at(x, y);
    }

    private boolean in(int x, int y) {
        return x >= 0 && y >= 0 && x < w && y < h;
    }

    private void lift(int x, int y, double change) {
        if (in(x, y)) light[y * w + x] += (float) change;
    }

    private void put(int x, int y, Palette color, double tone) {
        if (!in(x, y)) return;
        colors[y * w + x] = color;
        light[y * w + x] = (float) tone;
    }

    private double cloud(double x, double y, double size, int more) {
        return Palette.cloud((float) x, (float) y, (float) size, seed + more);
    }

    private int rim(int x, int y) {
        return Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y));
    }

    private boolean upright() {
        return h >= w;
    }

    /** Light catches the upper and the left edge, the others lie in shadow. Hard materials are chipped in places. */
    private void edges(double lit, double dark, double chips) {
        if (Math.min(w, h) < 4) return;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int near = rim(x, y);
            if (near > 1) continue;
            double part = near == 0 ? 1 : 0.4;
            boolean top = y == near, left = x == near, right = w - 1 - x == near, low = h - 1 - y == near;
            double change = face.equals("up") ? lit : face.equals("down") ? -dark : (top || left) && !(right || low) ? lit : (right || low) && !(top || left) ? -dark : 0;
            int along = top || low ? x : y;
            double worn = Palette.cloud(along, top ? 0 : low ? 90 : left ? 180 : 270, 4, seed + 31);
            if (chips > 0 && worn > 1 - chips) change = Math.abs(change) + 0.12;
            lift(x, y, change * part);
        }
    }

    /** Lines cut into the surface: dark, with a lit edge on their lower right. */
    private void engrave(boolean[] line, double depth) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (line[i]) light[i] -= (float) depth;
            else if (x > 0 && line[i - 1] || y > 0 && line[i - w]) light[i] += (float) (depth * 0.5);
        }
    }

    /** Inside a rectangle this far from the edge, with cut corners. */
    private boolean inside(int x, int y, int inset, int cut) {
        int l = x - inset, r = w - 1 - x - inset, t = y - inset, b = h - 1 - y - inset;
        return l >= 0 && r >= 0 && t >= 0 && b >= 0 && l + t >= cut && r + t >= cut && l + b >= cut && r + b >= cut;
    }

    private boolean[] outline(int inset, int cut) {
        boolean[] line = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) line[y * w + x] = inside(x, y, inset, cut) && !inside(x, y, inset + 1, cut);
        return line;
    }

    private static void trace(double x0, double y0, double x1, double y1, java.util.function.BiConsumer<Integer, Integer> dot) {
        int steps = (int) Math.max(1, Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))));
        for (int i = 0; i <= steps; i++) dot.accept((int) Math.round(x0 + (x1 - x0) * i / steps), (int) Math.round(y0 + (y1 - y0) * i / steps));
    }

    private void rivet(int x, int y, Palette color) {
        double[][] tones = {{-1, 0.92, -1}, {0.86, 0.72, 0.4}, {-1, 0.34, 0.12}};
        for (int dy = 0; dy < 3; dy++) for (int dx = 0; dx < 3; dx++) {
            if (tones[dy][dx] >= 0) put(x + dx, y + dy, color, tones[dy][dx]);
            else lift(x + dx, y + dy, -0.16);
        }
    }

    private void scratches(double perPixel) {
        int count = (int) Math.round(w * h * perPixel + random.nextDouble() * 0.8);
        for (int i = 0; i < count; i++) {
            double x = random.nextInt(w), y = random.nextInt(h), angle = Math.toRadians(random.nextBoolean() ? -52 + random.nextInt(24) : 20 + random.nextInt(30));
            double length = 3 + random.nextInt(9);
            trace(x, y, x + Math.cos(angle) * length, y + Math.sin(angle) * length, (px, py) -> {
                if (rim(px, py) < 1) return;
                lift(px, py, -0.2);
                lift(px, py + 1, 0.16);
            });
        }
    }

    /** Dirt that collects at the bottom and in patches. */
    private void grime(double amount) {
        if (face.equals("up")) return;
        add((x, y) -> -amount * Math.max(0, cloud(x, y, 8, 11) - 0.35) * (0.4 + 1.2 * Math.pow((y + 1.0) / h, 2)));
    }

    /** Patches of another material, mostly near the edges. */
    private void stains(Palette other, double from, double tone) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double here = cloud(x, y, 6, 21) * 0.72 + cloud(x, y, 2, 22) * 0.28 + Math.max(0, 3 - rim(x, y)) * 0.05;
            if (here > from) {
                colors[y * w + x] = other;
                light[y * w + x] = (float) (light[y * w + x] * 0.8 + tone + (here - from) * 0.5);
            }
        }
    }

    // ---- Hard surfaces ----

    private void metal(double tone, double stained, Palette stain) {
        boolean up = upright();
        set((x, y) -> tone + (cloud(x, y, 13, 1) - 0.5) * 0.2 + (cloud(up ? x : x / 7.0, up ? y / 7.0 : y, 1, 2) - 0.5) * 0.1
                + (face.equals("up") ? 0.1 : 0.12 * (0.5 - (double) y / h)));
        boolean big = w >= 18 && h >= 14, tall = h >= 30 && w >= 26;
        if (big) {
            int inset = Math.min(w, h) >= 28 ? 6 : 4, cut = Math.min(w, h) >= 28 ? 5 : 3;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (inside(x, y, inset + 1, cut)) lift(x, y, 0.05);
            boolean[] lines = outline(inset, cut);
            if (tall && !face.equals("up") && !face.equals("down")) { // a second seam: the plate is made of two parts
                int at = inset + (h - 2 * inset) * 2 / 3;
                for (int x = inset; x < w - inset; x++) {
                    int middle = Math.abs(x - (w - 1) / 2), drop = Math.max(0, 5 - middle / 2);
                    lines[Math.min(h - 1, at + drop) * w + x] = true;
                }
            }
            engrave(lines, 0.3);
            int step = Math.max(11, (w - 6) / Math.max(1, Math.round((w - 6) / 14f)));
            if (inset >= 6) {
                for (int x = 2; x <= w - 5; x += step) { rivet(x, 2, colors[0]); rivet(x, h - 5, colors[0]); }
                for (int y = 2 + step; y <= h - 5 - step / 2; y += step) { rivet(2, y, colors[0]); rivet(w - 5, y, colors[0]); }
            }
        } else if (w >= 12 && h >= 12) {
            engrave(outline(3, 2), 0.24);
        } else if (w >= 14 || h >= 14) { // a long strip gets a line along its middle
            boolean[] line = new boolean[w * h];
            if (w > h && h >= 6) for (int x = 3; x < w - 3; x++) line[h / 2 * w + x] = true;
            if (h > w && w >= 6) for (int y = 3; y < h - 3; y++) line[y * w + w / 2] = true;
            engrave(line, 0.2);
        }
        scratches(0.0035);
        grime(0.42);
        if (stain != null) stains(stain, 1 - stained, 0.06);
        edges(0.26, 0.24, 0.3);
    }

    /** Ice that creeps over the upper edges. */
    private void frost(double reach) {
        if (face.equals("down") || w < 6 || h < 6) return;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double near = face.equals("up") ? Math.max(0, 1 - rim(x, y) / 5.0) : Math.max(0, 1 - y / 7.0) + 0.5 * Math.max(0, 1 - Math.min(x, w - 1 - x) / 3.0) * Math.max(0, 1 - y / (h * 0.7));
            double here = near * 0.7 + cloud(x, y, 4, 41) * 0.5 + cloud(x, y, 1.5, 42) * 0.16;
            if (here > reach + 0.28) put(x, y, Palette.ICE, 0.6 + (here - reach - 0.28) * 0.9);
        }
    }

    private void rust() {
        set((x, y) -> 0.44 + (cloud(x, y, 5, 1) - 0.5) * 0.5 + (cloud(x, y, 1.6, 2) - 0.5) * 0.24 + 0.08 * (0.5 - (double) y / h));
        if (w >= 16 && h >= 12) engrave(outline(4, 2), 0.24);
        stains(MATERIALS.get("iron"), 0.68, 0.1); // where the metal still shows
        if (!face.equals("up") && !face.equals("down")) { // drips
            for (int i = 0; i < w / 9; i++) {
                int x = random.nextInt(w), from = random.nextInt(Math.max(1, h / 2)), length = 4 + random.nextInt(8);
                for (int d = 0; d < length; d++) lift(x, from + d, -0.16 * (1 - (double) d / length));
            }
        }
        edges(0.24, 0.22, 0.34);
    }

    /** What's below the armor: segments, like a bellows, with rods in front of it. */
    private void frame() {
        boolean up = h * 1.7 >= w;
        int step = 8;
        set((x, y) -> {
            int along = (up ? y : x) % step, across = up ? x : y, wide = up ? w : h;
            double tone = 0.36 + (along == 0 ? 0.2 : along == 1 ? 0.08 : along == step - 1 ? -0.26 : along == step - 2 ? -0.08 : 0);
            if (wide >= 14) tone += 0.12 * Math.sin((across + 0.5) / wide * Math.PI) - 0.05;
            return tone + (cloud(x, y, 5, 1) - 0.5) * 0.12;
        });
        int wide = up ? w : h, length = up ? h : w;
        if (wide >= 22 && length >= 16) {
            for (int side = 0; side < 2; side++) for (int along = 0; along < length; along++) {
                int middle = side == 0 ? wide / 4 : wide - 1 - wide / 4;
                double[] rod = {-0.3, 0.3, 0.12, -0.12, -0.34};
                for (int d = -2; d <= 2; d++) {
                    int x = up ? middle + d : along, y = up ? along : middle + d;
                    if (in(x, y)) light[y * w + x] = (float) (0.42 + rod[d + 2] + (along % 16 == 8 ? -0.16 : along % 16 == 9 ? 0.12 : 0));
                }
            }
        }
        edges(0.2, 0.18, 0.12);
    }

    private void gold() {
        boolean wide = w >= h;
        int length = wide ? w : h, height = wide ? h : w;
        set((x, y) -> 0.54 + (cloud(x, y, 9, 1) - 0.5) * 0.16 + 0.16 * Math.sin((x + y * 0.6) / 9.0 + seed) * 0.6 + 0.16 * (0.5 - (double) y / h));
        if (height >= 5 && length >= 12) {
            boolean[] line = new boolean[w * h];
            int middle = height / 2, step = height >= 8 ? 10 : 7, reach = Math.min(3, (height - 3) / 2);
            int start = (length - (length / step) * step) / 2;
            for (int i = 0; i < length; i++) {
                int at = Math.floorMod(i - start, step), d = Math.abs(at - step / 2);
                for (int off : new int[]{reach - d, d - reach}) { // a row of diamonds
                    if (d > reach) continue;
                    int x = wide ? i : middle + off, y = wide ? middle + off : i;
                    if (in(x, y)) line[y * w + x] = true;
                }
                if (d > reach) {
                    int x = wide ? i : middle, y = wide ? middle : i;
                    if (in(x, y)) line[y * w + x] = true;
                }
            }
            engrave(line, 0.32);
        }
        grime(0.3);
        edges(0.3, 0.28, 0.2);
    }

    private void bone() {
        boolean up = h * 1.3 >= w;
        int wide = up ? w : h, length = up ? h : w;
        boolean end = face.equals("up") || face.equals("down");
        set((x, y) -> {
            double along = up ? y : x, across = (up ? x : y) + 0.5;
            double tone = 0.62 + (cloud(across * 1.2, along / 8, 1.4, 1) - 0.5) * 0.12 + (cloud(x, y, 5, 2) - 0.5) * 0.18;
            if (wide <= 16 && !end) tone += 0.2 * Math.sin(Math.PI * Math.pow(across / wide, 0.7)) - 0.12; // round like a bone
            if (wide <= 16 && !end && length > wide * 1.5) tone -= 0.12 * Math.sin(Math.PI * (along + 0.5) / length); // thinner in the middle
            return end ? tone : tone + 0.18 * (0.45 - (double) y / h);
        });
        if (w * h > 60) {
            for (int i = 0; i < 1 + w * h / 460; i++) { // cracks
                double x = random.nextInt(w), y = random.nextInt(h);
                for (int part = 0; part < 3; part++) {
                    double nx = x + random.nextInt(5) - 2, ny = y + 2 + random.nextInt(3);
                    trace(x, y, nx, ny, (px, py) -> { lift(px, py, -0.24); lift(px + 1, py, 0.08); });
                    x = nx;
                    y = ny;
                }
            }
            for (int i = 0; i < w * h / 110; i++) lift(random.nextInt(w), random.nextInt(h), -0.14);
        }
        edges(0.14, 0.2, 0.1);
    }

    private void ice() {
        // Facets: every straight cut makes one side of it a little lighter
        int cuts = Math.min(w, h) < 8 ? 2 : 4;
        double[][] cut = new double[cuts][];
        for (int i = 0; i < cuts; i++) {
            double angle = random.nextDouble() * Math.PI;
            cut[i] = new double[]{Math.cos(angle), Math.sin(angle), w * (0.2 + 0.6 * random.nextDouble()), h * (0.2 + 0.6 * random.nextDouble()), random.nextBoolean() ? 0.1 : -0.1};
        }
        set((x, y) -> {
            double tone = 0.55 + (cloud(x, y, 6, 1) - 0.5) * 0.12;
            for (double[] c : cut) {
                double d = (x - c[2]) * c[0] + (y - c[3]) * c[1];
                tone += d > 0 ? c[4] : -c[4];
                if (Math.abs(d) < 0.6) tone += 0.2;
            }
            if (!face.equals("up") && !face.equals("down")) tone += 0.24 * (0.4 - (double) y / h);
            return tone;
        });
        if (w * h > 90) for (int i = 0; i < 1 + w * h / 500; i++) { // cracks inside
            double x = random.nextInt(w), y = random.nextInt(h);
            for (int part = 0; part < 3; part++) {
                double nx = x + random.nextInt(9) - 4, ny = y + random.nextInt(9) - 3;
                trace(x, y, nx, ny, (px, py) -> lift(px, py, 0.26));
                x = nx;
                y = ny;
            }
        }
        for (int i = 0; i < w * h / 130; i++) put(random.nextInt(w), random.nextInt(h), Palette.ICE, 1);
        edges(0.3, 0.16, 0.2);
    }

    private void wood() {
        boolean along = w >= h;
        set((x, y) -> {
            double a = along ? x : y, b = along ? y : x;
            double grain = cloud(a / 9, b * 1.1, 1, 1), fine = cloud(a / 4, b * 2, 1, 2);
            return 0.46 + (grain - 0.5) * 0.4 + (fine - 0.5) * 0.16 + (Math.floorMod((int) (b + grain * 3), 5) == 0 ? -0.14 : 0);
        });
        int length = along ? w : h, height = along ? h : w;
        if (length > 40) for (int from : new int[]{length / 5, length * 3 / 5}) { // bound with leather
            for (int a = from; a < Math.min(length, from + 9); a++) for (int b = 0; b < height; b++) {
                double tone = 0.5 + ((a + b) % 4 == 0 ? -0.24 : (a + b) % 4 == 1 ? 0.12 : 0);
                put(along ? a : b, along ? b : a, MATERIALS.get("leather"), tone);
            }
        }
        edges(0.16, 0.18, 0.2);
    }

    // ---- Soft surfaces ----

    private void cloth(Palette trim, String detail) {
        boolean side = !face.equals("up") && !face.equals("down");
        double fold = Math.max(7, w / Math.max(1.0, Math.round(w / 11.0)));
        set((x, y) -> {
            double deep = side ? 0.08 + 0.14 * y / h : 0.05, sway = 0.7 * Math.sin(y / 15.0 + seed % 7);
            double wave = Math.sin((x + 0.5) / fold * 2 * Math.PI + sway + seed % 5);
            double tone = 0.48 + deep * wave + (wave > 0.86 ? 0.07 : 0) - (wave < -0.9 ? 0.07 : 0);
            return tone + (cloud(x, y, 7, 1) - 0.5) * 0.12 + ((x + y) % 2 == 0 ? 0.015 : -0.015) + (side ? 0.1 * (0.5 - (double) y / h) : 0);
        });
        if (side && h >= 22 && w >= 10) { // an embroidered hem, frayed below
            int band = h >= 44 ? 9 : 6, from = h - band - 3;
            for (int x = 0; x < w; x++) for (int y = from; y < from + band; y++) {
                float old = light[y * w + x];
                int row = y - from;
                boolean rail = row == 0 || row == band - 1;
                boolean zigzag = Math.abs(Math.floorMod(x, 8) - 4) == Math.min(4, Math.round((row - 1) * 4f / (band - 3)));
                if (rail || zigzag) put(x, y, trim, old + (rail ? 0.1 : 0.02));
                else light[y * w + x] = old - 0.12f;
            }
            for (int x = 0; x < w; x++) {
                int gone = (int) (Palette.noise(x, 1, seed) * 3.4);
                for (int y = h - gone; y < h; y++) lift(x, y, -0.4);
            }
        }
        if (side && h >= 10) for (int x = 0; x < w; x++) { lift(x, 0, -0.12); lift(x, 1, -0.06); }
        edges(0.06, 0.14, 0);
    }

    private void leather() {
        set((x, y) -> 0.48 + (cloud(x, y, 9, 1) - 0.5) * 0.24 + (cells(x, y, 3.4, 2)[0] < 0.55 ? -0.09 : 0.02) + 0.12 * (0.5 - (double) y / h));
        for (int i = 0; i < w * h / 500; i++) { // creases
            double x = random.nextInt(w), y = random.nextInt(h);
            trace(x, y, x + 4 + random.nextInt(6), y + random.nextInt(5) - 2, (px, py) -> { lift(px, py, -0.16); lift(px, py + 1, 0.1); });
        }
        if (w >= 8 && h >= 8) { // stitches along the edge
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                if (rim(x, y) != 2) continue;
                boolean across = y == 2 || y == h - 3;
                int along = Math.floorMod(across ? x : y, 5);
                if (along < 3) put(x, y, MATERIALS.get("leather"), along == 2 ? 0.66 : 0.86);
                else lift(x, y, -0.24);
            }
        }
        edges(0.16, 0.2, 0.24);
    }

    /** Tufts that overlap like roof tiles, each with a dark gap around its tip. */
    private void fur() {
        double wide = 4.6, step = 11, length = 19;
        set((x, y) -> {
            double px = x + 0.5 + Math.sin(y / 11.0 + seed % 7) * 1.1, tone = 0.24;
            search:
            for (int r = -2; r <= h / step + 1; r++) for (int i = (int) Math.floor(px / wide) - 1; i <= px / wide + 1; i++) {
                double top = r * step + Palette.noise(i, 3, seed + 8) * step, t = (y - top) / (length * (0.8 + 0.4 * Palette.noise(i, r, seed + 1)));
                if (t < 0 || t > 1) continue;
                double bend = (Palette.noise(i, r, seed + 5) - 0.5) * 5 * t * t, off = px - (i + 0.5) * wide - bend - (Palette.noise(i, r, seed) - 0.5) * 1.6;
                double half = wide * 0.78 * Math.pow(1 - t, 0.55) + 0.25;
                if (Math.abs(off) > half) continue;
                tone = 0.33 + 0.27 * Math.pow(t, 1.3) + (Palette.noise(i, r, seed + 2) - 0.5) * 0.16 - 0.10 * off / half;
                if (t > 0.72) tone += 0.07;
                break search;
            }
            return tone + (cloud(x * 1.6, y / 9.0, 1.1, 3) - 0.5) * 0.24 + (cloud(x, y, 14, 4) - 0.5) * 0.12;
        });
        if (!face.equals("up") && !face.equals("down")) add((x, y) -> 0.16 * (0.5 - (double) y / h));
    }

    /** Thick, wrinkled skin. */
    private void hide() {
        set((x, y) -> {
            double bend = cloud(x, y, 9, 7) * 7, wrinkle = cloud(x / 3.2, y + bend, 1.7, 1), fold = Math.abs(cloud(x / 2.4, y + bend * 1.4, 7, 6) - 0.5);
            double tone = 0.5 + (cloud(x, y, 15, 2) - 0.5) * 0.36 + (wrinkle - 0.5) * 0.2;
            if (fold < 0.03) tone -= 0.2; // deep folds
            else if (fold < 0.07) tone += 0.05;
            if (Palette.noise(x, y, seed + 4) > 0.94) tone -= 0.1; // pores
            return tone + (face.equals("up") ? 0.06 : 0.22 * (0.45 - (double) y / h));
        });
        if (w >= 26 && h >= 26 && random.nextInt(3) > 0) scar(w * (0.25 + 0.4 * random.nextDouble()), h * (0.2 + 0.3 * random.nextDouble()), 14 + random.nextInt(10));
        edges(0.12, 0.18, 0);
    }

    private void flesh(Palette patch, double from) {
        set((x, y) -> 0.52 + (cloud(x, y, 8, 1) - 0.5) * 0.3 + (cloud(x, y, 2.4, 2) - 0.5) * 0.12 + (face.equals("up") ? 0.06 : 0.16 * (0.5 - (double) y / h)));
        for (int i = 0; i < w * h / 380; i++) { // folds and veins
            double x = random.nextInt(w), y = random.nextInt(h), bend = random.nextDouble() * 2 - 1;
            for (int part = 0; part < 3; part++) {
                double nx = x + 3 + random.nextInt(3), ny = y + bend * (part + 1);
                trace(x, y, nx, ny, (px, py) -> { lift(px, py, -0.15); lift(px, py + 1, 0.09); });
                x = nx;
                y = ny;
            }
        }
        if (from < 1) stains(patch, from, 0.02);
        if (w >= 20 && h >= 18 && random.nextInt(5) > 1) scar(w * (0.2 + 0.5 * random.nextDouble()), h * (0.2 + 0.4 * random.nextDouble()), 9 + random.nextInt(8));
        edges(0.1, 0.16, 0);
    }

    /** An old wound with stitches across it. */
    private void scar(double x, double y, int length) {
        Palette raw = MATERIALS.get("crimson");
        double slope = 0.4 + random.nextDouble() * 0.7;
        for (int i = 0; i < length; i++) {
            int px = (int) Math.round(x + i), py = (int) Math.round(y + i * slope);
            if (rim(px, py) < 1) continue;
            put(px, py, raw, 0.36);
            lift(px, py + 1, 0.16);
            if (i % 4 == 2) for (int d = -2; d <= 2; d++) if (d != 0) put(px + d, py - d, MATERIALS.get("bone"), d < 0 ? 0.34 : 0.22);
        }
    }

    /** Cells of about this size: {how far from the border between two cells, a number of the cell}. */
    private double[] cells(double x, double y, double size, int more) {
        double first = 1e9, second = 1e9;
        float number = 0;
        int cx = (int) Math.floor(x / size), cy = (int) Math.floor(y / size);
        for (int i = cx - 1; i <= cx + 1; i++) for (int j = cy - 1; j <= cy + 1; j++) {
            double dx = (i + Palette.noise(i, j, seed + more)) * size - x, dy = (j + Palette.noise(i, j, seed + more + 50)) * size - y;
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d < first) {
                second = first;
                first = d;
                number = Palette.noise(i, j, seed + more + 99);
            } else if (d < second) second = d;
        }
        return new double[]{second - first, number};
    }

    // ---- Features of single boxes ----

    private void feature(String detail) {
        boolean front = face.equals("north"), side = front || face.equals("south") || face.equals("east") || face.equals("west");
        switch (detail) {
            case "skull" -> { if (front) skull(); else if (side) seams(); }
            case "mask" -> { if (face.equals("up")) crown(); else if (side) seams(); }
            case "mouth" -> { if (front) mouth(h * 11 / 16, 3); }
            case "maw" -> { if (side && !face.equals("south")) mouth(h - 5, 4); }
            case "gums" -> { if (side && !face.equals("south")) gums(); }
            case "beard" -> { if (side) beard(front); }
            case "blade" -> { if (face.equals("east") || face.equals("west")) blade(true); }
            case "axe" -> { if (face.equals("east") || face.equals("west")) blade(false); }
            case "cape" -> { if (face.equals("south")) snowflake(); }
            case "saddle" -> { if (face.equals("up")) engrave(outline(6, 6), 0.24); }
            case "shield" -> { if (face.equals("east") || face.equals("west")) shield(); }
            default -> throw new IllegalStateException("no such detail: " + detail);
        }
    }

    /** Hollow cheeks, a nose and a row of teeth. The eyes are boxes of their own. */
    private void skull() {
        int middle = w / 2, nose = h * 9 / 16;
        for (int y = 0; y < 5; y++) for (int x = -1 - y / 2; x <= y / 2; x++) put(middle + x, nose + y, MATERIALS.get("bone"), y == 4 && x == 0 ? 0.3 : 0.02);
        int top = h - 8;
        for (int x = 3; x < w - 3; x++) {
            put(x, top, MATERIALS.get("bone"), 0.08);
            for (int y = top + 1; y < h - 1; y++) if ((x - middle) % 3 == 0) put(x, y, MATERIALS.get("bone"), 0.1); else lift(x, y, 0.12);
        }
        for (int y = h * 9 / 16; y < h; y++) for (int x = 0; x < w; x++) {
            int out = Math.min(x, w - 1 - x);
            if (out < 3) lift(x, y, -0.3 + out * 0.08);
        }
        lift(middle - 4, 3, -0.2);
        seams();
    }

    /** Where the plates of a skull meet. */
    private void seams() {
        double x = w * 0.45;
        for (int y = 0; y < h / 3; y++) {
            x += random.nextInt(3) - 1;
            lift((int) x, y, -0.26);
            lift((int) x + 1, y, 0.1);
        }
    }

    /** The top of the horned skull that the Beastmaster wears. */
    private void crown() {
        for (int y = 0; y < h; y++) {
            lift(w / 2, y, -0.2 + 0.1 * Palette.noise(3, y, seed));
            lift(w / 2 + 1, y, 0.12);
            for (int side = -1; side <= 1; side += 2) lift(w / 2 + side * (int) (w * 0.28), y, -0.12);
        }
    }

    private void mouth(int at, int tooth) {
        Palette gums = MATERIALS.get("crimson");
        for (int x = 2; x < w - 2; x++) {
            for (int y = at; y < Math.min(h - 1, at + 4); y++) put(x, y, gums, y == at ? 0.02 : 0.14);
            int part = Math.floorMod(x, tooth + 1);
            if (part < tooth) put(x, at + 1, MATERIALS.get("bone"), 0.72 - part * 0.12);
            if (part > 0 && part < tooth) put(x, at + 2, MATERIALS.get("bone"), 0.55);
            lift(x, at - 1, -0.12);
        }
    }

    private void gums() {
        Palette gums = MATERIALS.get("crimson");
        for (int x = 1; x < w - 1; x++) {
            put(x, 0, MATERIALS.get("bone"), x % 4 == 3 ? 0.1 : 0.66);
            put(x, 1, x % 4 == 3 ? gums : MATERIALS.get("bone"), x % 4 == 3 ? 0.1 : 0.5);
            put(x, 2, gums, 0.36);
            put(x, 3, gums, 0.2);
        }
    }

    private void beard(boolean front) {
        Palette grey = Palette.GREY;
        for (int x = 0; x < w; x++) {
            int middle = Math.abs(x - w / 2), from = front ? h * 10 / 16 + (middle < w / 5 ? 2 : -middle / 5) : h * 9 / 16 + (int) (Palette.noise(x, 3, seed) * 3);
            for (int y = from; y < h; y++) put(x, y, grey, 0.4 + (cloud(x * 1.5, y / 5.0, 1, 61) - 0.5) * 0.5 + (y == from ? -0.16 : 0.12 * (y - from) / (h - from)));
        }
        if (front) for (int x = w / 2 - 4; x <= w / 2 + 3; x++) put(x, h * 13 / 16, grey, 0.02);
        if (front) for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 5; i++) lift(w / 2 + side * (5 + i), h * 5 / 16 + i, -0.2); // lines under the eyes
    }

    /** A ground edge: on both long sides of a sword, or only below on an axe, which has blood on it. */
    private void blade(boolean sword) {
        int wide = Math.max(3, h / 5);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int below = h - 1 - y, above = y, near = sword ? Math.min(below, above) : below;
            if (near < wide) {
                light[y * w + x] = (float) (0.94 - 0.3 * near / wide + (Palette.noise(x, y, seed) - 0.5) * 0.08);
                if (near == 0 && Palette.noise(x / 2, 7, seed) > 0.8) light[y * w + x] = 0.4f; // notches
            } else if (near == wide) lift(x, y, -0.3);
        }
        if (sword && h >= 12) for (int x = 4; x < w - 4; x++) { lift(x, h / 2, -0.24); lift(x, h / 2 + 1, 0.14); }
        if (!sword) for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            double wet = cloud(x, y / 1.6, 5, 71) + 0.55 * y / h;
            if (wet > 1.02) put(x, y, MATERIALS.get("crimson"), 0.34 + (wet - 1.02) * 1.6);
        }
    }

    private void snowflake() {
        int cx = w / 2, cy = h * 5 / 12;
        double size = w * 0.36;
        for (int arm = 0; arm < 6; arm++) {
            double angle = Math.toRadians(60 * arm + 30), dx = Math.cos(angle), dy = Math.sin(angle);
            trace(cx, cy, cx + dx * size, cy + dy * size, (x, y) -> { put(x, y, Palette.ICE, 0.56); lift(x + 1, y + 1, -0.06); });
            for (double at : new double[]{0.45, 0.75}) for (int side = -1; side <= 1; side += 2) {
                double turn = angle + side * Math.toRadians(55), from = size * at, length = size * 0.24;
                trace(cx + dx * from, cy + dy * from, cx + dx * from + Math.cos(turn) * length, cy + dy * from + Math.sin(turn) * length, (x, y) -> put(x, y, Palette.ICE, 0.5));
            }
        }
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) put(cx + x, cy + y, Palette.ICE, 0.8);
    }

    private void shield() {
        engrave(outline(3, 8), 0.3);
        for (int[] at : new int[][]{{5, 12}, {w - 8, 12}, {5, h - 15}, {w - 8, h - 15}, {w / 2 - 1, 5}, {w / 2 - 1, h - 8}}) rivet(at[0], at[1], MATERIALS.get("iron"));
    }

    // ---- Light ----

    /** A box that glows as a whole: the middle is brightest. Grey, because the game multiplies it with the glow color. */
    static void glow(BufferedImage image, int left, int top, int w, int h, int seed) {
        boolean core = w >= 12 && h >= 8, strip = !core && Math.max(w, h) >= 14;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double dx = Math.abs((x + 0.5) / w - 0.5) * 2, dy = Math.abs((y + 0.5) / h - 0.5) * 2, out = Math.max(dx, dy);
            double tone = 1 - 0.34 * out * out + (Palette.cloud(x, y, 3, seed) - 0.5f) * 0.1;
            if (core) {
                int rim = Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y));
                double ring = Math.hypot(dx, dy);
                tone = rim == 0 ? 0.46 : rim == 1 ? 0.7 : 1 - 0.3 * ring * ring;
                if (Math.abs(ring - 0.62) < 1.6 / Math.min(w, h) + 0.03) tone -= 0.22; // a ring, like a lens
                if (rim > 1 && (x - w / 2 == (y - h / 2) || x - w / 2 == -(y - h / 2)) && ring > 0.66) tone -= 0.16;
            } else if (strip) {
                int along = w > h ? x : y;
                if (along % 9 == 8) tone -= 0.3;
            }
            int grey = (int) Math.clamp(Math.round(tone * 8) / 8.0 * 255, 60, 255);
            image.setRGB(left + x, top + y, 0xFF000000 | grey << 16 | grey << 8 | grey);
        }
    }

    /** Glowing lines on a box that's otherwise invisible, so they lie on the surface below it. */
    static void lines(BufferedImage image, int left, int top, int w, int h, String pattern, int seed) {
        int[] grey = new int[w * h];
        Random random = new Random(seed);
        java.util.function.BiConsumer<Integer, Integer> bright = (x, y) -> { if (x >= 0 && y >= 0 && x < w && y < h) grey[y * w + x] = 255; };
        java.util.function.BiConsumer<Integer, Integer> dim = (x, y) -> { if (x >= 0 && y >= 0 && x < w && y < h && grey[y * w + x] == 0) grey[y * w + x] = 150; };
        switch (pattern) {
            case "runes" -> { // a row of signs along the longer side
                boolean across = w >= h;
                int length = across ? w : h, step = across ? 8 : 10, count = Math.max(1, (length > 40 ? length - 22 : length - 4) / step);
                int from = ((across ? w : h) - count * step) / 2 + 1;
                for (int i = 0; i < count; i++) {
                    int x = across ? from + i * step : w / 2 - 2, y = across ? h / 2 - 3 : from + i * step;
                    rune(random, x, y, bright);
                }
            }
            case "circuit" -> { // from the middle outwards, with bends and round ends
                for (int side = -1; side <= 1; side += 2) for (int i = 0; i < Math.max(2, h / 12); i++) {
                    double y = h * (i + 0.5) / Math.max(2, h / 12), x = w / 2.0 + side * w * 0.16, bend = w * (0.1 + 0.07 * ((i * 7 + 3) % 4)), fall = (i % 2 == 0 ? -1 : 1) * h * 0.09;
                    double x2 = x + side * bend, x3 = x2 + side * Math.abs(fall), x4 = w / 2.0 + side * (w / 2.0 - 5 - (i * 5) % 7);
                    for (int thick = 0; thick < 2; thick++) {
                        trace(x, y + thick, x2, y + thick, bright);
                        trace(x2, y + thick, x3, y + fall + thick, bright);
                        trace(x3, y + fall + thick, x4, y + fall + thick, bright);
                    }
                    int ex = (int) Math.round(x4), ey = (int) Math.round(y + fall);
                    for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 3; dy++) if (Math.abs(dx) == 2 || dy == -2 || dy == 3) bright.accept(ex + side * 2 + dx, ey + dy);
                }
            }
            case "veins" -> {
                for (int i = 0; i < Math.max(2, w * h / 420); i++) branch(random, random.nextInt(w), random.nextInt(h), random.nextDouble() * Math.PI * 2, 7 + random.nextInt(8), 2, bright, dim);
            }
            case "cracks" -> {
                for (int i = 0; i < Math.max(2, (w + h) / 22); i++) {
                    boolean top2 = random.nextBoolean();
                    double x = top2 ? random.nextInt(w) : random.nextBoolean() ? 0 : w - 1, y = top2 ? 0 : random.nextInt(h);
                    branch(random, x, y, Math.atan2(h / 2.0 - y, w / 2.0 - x), 6 + random.nextInt(8), 1, bright, dim);
                }
            }
            case "mark" -> { // a claw mark: three slashes
                for (int i = -1; i <= 1; i++) {
                    double x = w / 2.0 + i * w * 0.2, half = h * (i == 0 ? 0.36 : 0.28);
                    trace(x + half * 0.35, h / 2.0 - half, x - half * 0.35, h / 2.0 + half, bright);
                    trace(x + half * 0.2 + 1, h / 2.0 - half * 0.6, x - half * 0.2 + 1, h / 2.0 + half * 0.6, bright);
                }
            }
            default -> throw new IllegalStateException("no such pattern: " + pattern);
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int g = grey[y * w + x];
            image.setRGB(left + x, top + y, g == 0 ? 0 : 0xFF000000 | g << 16 | g << 8 | g);
        }
    }

    /** One sign, 5 wide and 7 high: a stem and two or three strokes. */
    private static void rune(Random random, int x, int y, java.util.function.BiConsumer<Integer, Integer> dot) {
        int stem = random.nextInt(3) * 2;
        trace(x + stem, y, x + stem, y + 6, dot);
        for (int i = 0; i < 2 + random.nextInt(2); i++) {
            int from = random.nextInt(4) * 2, to = Math.clamp(from + (random.nextInt(3) - 1) * 2, 0, 6), far = stem == 0 ? 4 : stem == 4 ? 0 : random.nextBoolean() ? 0 : 4;
            trace(x + stem, y + from, x + far, y + to, dot);
        }
    }

    private static void branch(Random random, double x, double y, double angle, int length, int split, java.util.function.BiConsumer<Integer, Integer> bright, java.util.function.BiConsumer<Integer, Integer> dim) {
        for (int i = 0; i < length; i++) {
            angle += (random.nextDouble() - 0.5) * 1.1;
            double nx = x + Math.cos(angle) * 1.6, ny = y + Math.sin(angle) * 1.6;
            trace(x, y, nx, ny, i < length * 0.7 ? bright : dim);
            x = nx;
            y = ny;
            if (split > 0 && i > 2 && random.nextInt(4) == 0) branch(random, x, y, angle + (random.nextBoolean() ? 0.9 : -0.9), length / 2, split - 1, dim, dim);
        }
    }
}
