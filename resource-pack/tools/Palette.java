/**
 * A material's colors: one for the outline, and 9 tones from shadow to highlight. A painter only decides how much
 * light a pixel gets (0 = black shadow, 1 = highlight), and the material turns that into one of its few clean tones.
 */
record Palette(int outline, int[] tones) {

    static final int TONES = 9;

    static final Palette
            TITANIUM = of("161c26 2e3949 4f6074 7f93a6 b0c3d2 deebf4 ffffff"),
            DARK = of("090c12 141a23 232c38 364250 505f6f 788a9b b4c6d4"),
            GOLD = of("2e1804 5e3508 9c600f d19324 f6c445 ffe88a fffce0"),
            ICE = of("0b2550 17457f 2c74b8 57aee6 97dcfb d9f7ff ffffff"),
            BLOOD = of("1f0208 46060f 7d0d1a b81a25 ea3f3c ff8a78 ffd9c9"),
            LEATHER = of("1a0e07 38200f 5c381d 84552d ad7841 d8a566 f6d49c"),
            EMBER = of("3b0c02 7a1f04 c74608 f97a14 ffae2e ffde66 fffbd6"),
            STONE = of("121318 25272e 3e414a 5d616c 7f8490 a9aeb9 dcdfe6"),
            BONE = of("2f2719 574b34 8d7f60 bcae8a dfd4b0 f6efd6 ffffff"),
            FLESH = of("23070e 4c121c 7d2429 ad4239 d66b56 f4a184 ffd9c2"),
            MOSS = of("0f1d0a 1f3a16 3a6424 5f9538 93cb51 cdf38a f8ffe0"),
            CYAN = of("06283f 0b4f78 1183b4 28bdec 6de6ff c4f8ff ffffff"),
            GREEN = of("0c2c0a 1c5a16 36962a 6fe03a a6f56b dcffb4 ffffff"),
            RED = of("30040a 6b0a14 b3161f f2352f ff6d55 ffb59b fff0e6"),
            CLOTH = of("0a1228 14234a 1f3869 2f528f 4a74b5 7ba2d8 bcd6f5"),
            PIG = of("2a0c10 5b2226 94433f c86e62 e89a86 f9c5af ffe9da"),
            FUR = of("170e08 31210f 50371c 74532f 987247 bf9969 e4c79b"),
            GREY = of("16181d 2f343c 4e5661 757f8a 9ea8b1 c6ced4 f0f4f6"),
            WHITE = of("4a525c 8d99a6 b5c1cc d5dee6 eef4f8 ffffff ffffff");

    /** "outline shadow ... highlight", as hex colors. The tones between them are mixed. */
    static Palette of(String colors) {
        String[] keys = colors.trim().split("\\s+");
        int[] tones = new int[TONES];
        int last = keys.length - 2;
        for (int i = 0; i < TONES; i++) {
            float at = i * last / (float) (TONES - 1);
            int low = Math.min(last - 1, (int) at);
            tones[i] = mix(hex(keys[low + 1]), hex(keys[low + 2]), at - low);
        }
        return new Palette(hex(keys[0]), tones);
    }

    int at(float light) {
        return tones[Math.clamp(Math.round(light * (TONES - 1)), 0, TONES - 1)];
    }

    static int hex(String color) {
        return Integer.parseInt(color, 16);
    }

    /** Mixes light and not color numbers, so nothing turns muddy in between. */
    static int mix(int a, int b, float part) {
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            double x = Math.pow((a >> shift & 255) / 255.0, 2.2), y = Math.pow((b >> shift & 255) / 255.0, 2.2);
            mixed |= (int) Math.round(Math.pow(x + (y - x) * part, 1 / 2.2) * 255) << shift;
        }
        return mixed;
    }

    /** Light added on light: never darker than either. */
    static int screen(int base, int light, float strength) {
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float x = (base >> shift & 255) / 255f, y = (light >> shift & 255) / 255f * strength;
            mixed |= Math.round((1 - (1 - x) * (1 - y)) * 255) << shift;
        }
        return mixed;
    }

    static float noise(int x, int y, int seed) {
        int n = x * 374761393 + y * 668265263 + seed * 1274126177;
        n = (n ^ n >>> 13) * 1274126177;
        n = (n ^ n >>> 15) * 852151;
        return ((n ^ n >>> 16) & 0xffff) / 65536f;
    }

    /** Soft patches of about this many pixels. */
    static float cloud(float x, float y, float size, int seed) {
        x /= size;
        y /= size;
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        float across = x - left, down = y - top;
        across = across * across * (3 - 2 * across);
        down = down * down * (3 - 2 * down);
        float upper = noise(left, top, seed) * (1 - across) + noise(left + 1, top, seed) * across;
        float lower = noise(left, top + 1, seed) * (1 - across) + noise(left + 1, top + 1, seed) * across;
        return upper * (1 - down) + lower * down;
    }
}
