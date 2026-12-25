import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * A small picture that's built up shape by shape. Every shape has a material and a form (flat, beveled, round), gets its
 * light from the top left and throws a small shadow on what's below it. In the end every pixel becomes one of its
 * material's few tones, so it looks like pixel art and not like a shrunken photo.
 */
final class Sprite {

    private static final int FINE = 8; // samples per pixel, in both directions
    private static final float LIGHT_X = -0.50f, LIGHT_Y = -0.66f, LIGHT_Z = 0.56f;

    final int size;
    private final Palette[] material;
    private final float[] light;
    private final boolean[] glowing;
    /** The pixels of the shape that was added last. */
    private boolean[] last;

    Sprite(int size) {
        this.size = size;
        material = new Palette[size * size];
        light = new float[size * size];
        glowing = new boolean[size * size];
        last = new boolean[size * size];
    }

    /**
     * @param width  how far from the edge the slope goes
     * @param tone   light on its flat parts
     * @param depth  how steep the slope is
     * @param shine  how bright the reflection is on the side that faces the light
     * @param shadow how dark its shadow is on what's below
     */
    record Form(float width, boolean round, float tone, float depth, float shine, float shadow) {
        static Form flat(double tone) { return new Form(0, false, (float) tone, 0, 0, 0.16f); }
        static Form bevel(double width) { return new Form((float) width, false, 0.55f, 0.75f, 0, 0.2f); }
        static Form round(double width) { return new Form((float) width, true, 0.52f, 1, 0, 0.2f); }
        Form tone(double tone) { return new Form(width, round, (float) tone, depth, shine, shadow); }
        Form depth(double depth) { return new Form(width, round, tone, (float) depth, shine, shadow); }
        Form shine(double shine) { return new Form(width, round, tone, depth, (float) shine, shadow); }
        Form shadow(double shadow) { return new Form(width, round, tone, depth, shine, (float) shadow); }
    }

    interface Change { float at(int x, int y, float light); }

    // ---- Shapes ----

    /** An SVG path with M L Q C Z, in pixels. */
    static Path2D path(String text) {
        Path2D path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        String[] w = text.trim().replace(',', ' ').split("\\s+");
        int i = 0;
        char command = 'M';
        while (i < w.length) {
            if (Character.isLetter(w[i].charAt(0))) command = w[i++].charAt(0);
            int count = switch (command) { case 'M', 'L' -> 2; case 'Q' -> 4; case 'C' -> 6; default -> 0; };
            double[] n = new double[count];
            for (int k = 0; k < count; k++) n[k] = Double.parseDouble(w[i++]);
            switch (command) {
                case 'M' -> { path.moveTo(n[0], n[1]); command = 'L'; }
                case 'L' -> path.lineTo(n[0], n[1]);
                case 'Q' -> path.quadTo(n[0], n[1], n[2], n[3]);
                case 'C' -> path.curveTo(n[0], n[1], n[2], n[3], n[4], n[5]);
                default -> path.closePath();
            }
        }
        return path;
    }

    static Shape circle(double x, double y, double radius) {
        return oval(x, y, radius, radius);
    }

    static Shape oval(double x, double y, double rx, double ry) {
        return new Ellipse2D.Double(x - rx, y - ry, rx * 2, ry * 2);
    }

    static Shape box(double x1, double y1, double x2, double y2) {
        return path("M " + x1 + " " + y1 + " L " + x2 + " " + y1 + " " + x2 + " " + y2 + " " + x1 + " " + y2 + " Z");
    }

    static Shape band(Shape line, double width) {
        return new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(line);
    }

    static Shape turned(Shape shape, double degrees, double x, double y) {
        return AffineTransform.getRotateInstance(Math.toRadians(degrees), x, y).createTransformedShape(shape);
    }

    static Shape moved(Shape shape, double x, double y) {
        return AffineTransform.getTranslateInstance(x, y).createTransformedShape(shape);
    }

    /** The shape and its mirror image, on the right half. */
    Shape both(Shape shape) {
        Area area = new Area(shape);
        area.add(new Area(flipped(shape)));
        return area;
    }

    Shape both(String path) {
        return both(path(path));
    }

    Shape flipped(Shape shape) {
        AffineTransform mirror = new AffineTransform(-1, 0, 0, 1, size, 0);
        return mirror.createTransformedShape(shape);
    }

    static Shape without(Shape shape, Shape hole) {
        Area area = new Area(shape);
        area.subtract(new Area(hole));
        return area;
    }

    static Shape within(Shape shape, Shape limit) {
        Area area = new Area(shape);
        area.intersect(new Area(limit));
        return area;
    }

    // ---- Painting ----

    Sprite add(String path, Palette colors, Form form) {
        return add(path(path), colors, form);
    }

    Sprite add(Shape shape, Palette colors, Form form) {
        int fine = size * FINE;
        boolean[] mask = mask(shape);
        float[] height = height(mask, form);
        boolean[] now = new boolean[size * size];
        float[] bright = new float[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int covered = 0;
            float sum = 0;
            for (int fy = y * FINE; fy < (y + 1) * FINE; fy++) for (int fx = x * FINE; fx < (x + 1) * FINE; fx++) {
                if (!mask[fy * fine + fx]) continue;
                covered++;
                sum += lit(height, fine, fx, fy, form);
            }
            now[y * size + x] = covered * 2 >= FINE * FINE;
            if (covered > 0) bright[y * size + x] = sum / covered;
        }
        write(now, colors, form.shadow, (x, y, old) -> bright[y * size + x], false);
        return this;
    }

    /** Light of its own: brightest in the middle, and it shines on what's around it. */
    Sprite glow(Shape shape, Palette colors, double x, double y, double radius, double middle, double edge) {
        boolean[] now = pixels(shape);
        write(now, colors, 0, (px, py, old) -> {
            double away = Math.min(1, Math.hypot(px + 0.5 - x, py + 0.5 - y) / radius);
            return (float) (middle + (edge - middle) * away);
        }, true);
        return this;
    }

    private void write(boolean[] now, Palette colors, float shadow, Change change, boolean glow) {
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            if (now[i] || material[i] == null || glowing[i]) continue;
            if (x > 0 && now[i - 1] || y > 0 && now[i - size] || x > 0 && y > 0 && now[i - size - 1]) light[i] -= shadow;
        }
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            if (!now[i]) continue;
            material[i] = colors;
            light[i] = change.at(x, y, light[i]);
            glowing[i] = glow;
        }
        last = now;
    }

    /** Changes the light on the shape that was added last. */
    Sprite each(Change change) {
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            if (last[i]) light[i] = change.at(x, y, light[i]);
        }
        return this;
    }

    /** Rough patches of one and two pixels. */
    Sprite grain(double amount, int seed) {
        return each((x, y, v) -> v + (float) amount * (Palette.cloud(x, y, 2.3f, seed) + Palette.noise(x, y, seed) * 0.6f - 0.8f));
    }

    /** Fine lines, as on brushed metal, wood or fur. The direction is (dx, dy). */
    Sprite streaks(double dx, double dy, double amount, int seed) {
        double length = Math.hypot(dx, dy);
        return each((x, y, v) -> {
            double along = (x * dx + y * dy) / length, across = (x * dy - y * dx) / length;
            return v + (float) amount * (Palette.cloud((float) along / 5, (float) across, 1, seed) - 0.5f);
        });
    }

    /** Lighter on one side and darker on the other. (dx, dy) points to the dark side. */
    Sprite fade(double dx, double dy, double amount) {
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (last[y * size + x]) {
            low = Math.min(low, x * dx + y * dy);
            high = Math.max(high, x * dx + y * dy);
        }
        double from = low, range = Math.max(1, high - low);
        return each((x, y, v) -> v - (float) (amount * ((x * dx + y * dy - from) / range - 0.5)));
    }

    interface Dot { void at(int x, int y); }

    private static void walk(String points, Dot dot) {
        String[] w = points.trim().replace(',', ' ').split("\\s+");
        int[] n = Arrays.stream(w).mapToInt(Integer::parseInt).toArray();
        for (int i = 0; i + 3 < n.length; i += 2) {
            int steps = Math.max(Math.abs(n[i + 2] - n[i]), Math.abs(n[i + 3] - n[i + 1]));
            for (int s = i == 0 ? 0 : 1; s <= steps; s++) {
                dot.at(n[i] + Math.round((n[i + 2] - n[i]) * s / (float) Math.max(1, steps)), n[i + 1] + Math.round((n[i + 3] - n[i + 1]) * s / (float) Math.max(1, steps)));
            }
        }
        if (n.length == 2) dot.at(n[0], n[1]);
    }

    /** A line of pixels that gets lighter or darker. "x,y x,y ..." */
    Sprite line(String points, double change) {
        walk(points, (x, y) -> { if (filled(x, y)) light[y * size + x] += (float) change; });
        return this;
    }

    /** A line cut into the surface: dark, with a lit edge below it. */
    Sprite groove(String points, double depth) {
        boolean[] cut = new boolean[size * size];
        walk(points, (x, y) -> { if (filled(x, y)) cut[y * size + x] = true; });
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            if (cut[i]) light[i] -= (float) depth;
            else if (filled(x, y) && !glowing[i] && (x > 0 && cut[i - 1] || y > 0 && cut[i - size])) light[i] += (float) depth * 0.45f;
        }
        return this;
    }

    /** Lines of one material. */
    Sprite ink(String points, Palette colors, double tone) {
        walk(points, (x, y) -> set(x, y, colors, tone, false));
        return this;
    }

    /** Lines that glow. */
    Sprite vein(String points, Palette colors, double tone) {
        walk(points, (x, y) -> set(x, y, colors, tone, true));
        return this;
    }

    private void set(int x, int y, Palette colors, double tone, boolean glow) {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        material[y * size + x] = colors;
        light[y * size + x] = (float) tone;
        glowing[y * size + x] = glow;
    }

    /** 2x2 rivets. "x,y x,y ..." is their top left pixel. */
    Sprite rivets(String points, Palette colors) {
        String[] w = points.trim().replace(',', ' ').split("\\s+");
        for (int i = 0; i < w.length; i += 2) {
            int x = Integer.parseInt(w[i]), y = Integer.parseInt(w[i + 1]);
            for (int dx = 0; dx < 3; dx++) for (int dy = 0; dy < 3; dy++) {
                if ((dx == 2 || dy == 2) && dx + dy > 2 && filled(x + dx, y + dy)) light[(y + dy) * size + x + dx] -= 0.18f;
            }
            set(x, y, colors, 0.98, false);
            set(x + 1, y, colors, 0.68, false);
            set(x, y + 1, colors, 0.62, false);
            set(x + 1, y + 1, colors, 0.25, false);
        }
        return this;
    }

    /** White reflections, one pixel each. */
    Sprite sparkle(String points) {
        String[] w = points.trim().replace(',', ' ').split("\\s+");
        for (int i = 0; i < w.length; i += 2) set(Integer.parseInt(w[i]), Integer.parseInt(w[i + 1]), Palette.WHITE, 1, true);
        return this;
    }

    Sprite erase(Shape shape) {
        boolean[] gone = pixels(shape);
        for (int i = 0; i < gone.length; i++) if (gone[i]) { material[i] = null; glowing[i] = false; }
        return this;
    }

    private boolean filled(int x, int y) {
        return x >= 0 && y >= 0 && x < size && y < size && material[y * size + x] != null;
    }

    // ---- Light on a shape ----

    private boolean[] mask(Shape shape) {
        int fine = size * FINE;
        BufferedImage image = new BufferedImage(fine, fine, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        g.scale(FINE, FINE);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.dispose();
        byte[] data = ((java.awt.image.DataBufferByte) image.getRaster().getDataBuffer()).getData();
        boolean[] mask = new boolean[fine * fine];
        for (int i = 0; i < mask.length; i++) mask[i] = data[i] != 0;
        return mask;
    }

    boolean[] pixels(Shape shape) {
        boolean[] mask = mask(shape), pixels = new boolean[size * size];
        int fine = size * FINE;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int covered = 0;
            for (int fy = y * FINE; fy < (y + 1) * FINE; fy++) for (int fx = x * FINE; fx < (x + 1) * FINE; fx++) if (mask[fy * fine + fx]) covered++;
            pixels[y * size + x] = covered * 2 >= FINE * FINE;
        }
        return pixels;
    }

    private float[] height(boolean[] mask, Form form) {
        int fine = size * FINE;
        float[] height = new float[fine * fine];
        if (form.width <= 0) return height;
        float[] away = distance(mask, fine);
        float width = form.width * FINE;
        for (int i = 0; i < height.length; i++) {
            float d = Math.min(away[i], width);
            height[i] = form.depth * (form.round ? (float) Math.sqrt(Math.max(0, width * width - (width - d) * (width - d))) : d);
        }
        return blurred(blurred(height, fine), fine);
    }

    private float lit(float[] height, int fine, int x, int y, Form form) {
        if (form.width <= 0) return form.tone;
        float dx = (height[y * fine + Math.min(fine - 1, x + 1)] - height[y * fine + Math.max(0, x - 1)]) / 2;
        float dy = (height[Math.min(fine - 1, y + 1) * fine + x] - height[Math.max(0, y - 1) * fine + x]) / 2;
        float length = (float) Math.sqrt(dx * dx + dy * dy + 1);
        float facing = (-dx * LIGHT_X - dy * LIGHT_Y + LIGHT_Z) / length;
        float shine = (float) Math.pow(Math.max(0, facing), 24) * form.shine;
        return form.tone + (facing - LIGHT_Z) * 0.85f + shine;
    }

    private static float[] blurred(float[] in, int fine) {
        int reach = 2;
        float[] across = new float[in.length], out = new float[in.length];
        for (int y = 0; y < fine; y++) for (int x = 0; x < fine; x++) {
            float sum = 0;
            for (int d = -reach; d <= reach; d++) sum += in[y * fine + Math.clamp(x + d, 0, fine - 1)];
            across[y * fine + x] = sum / (2 * reach + 1);
        }
        for (int y = 0; y < fine; y++) for (int x = 0; x < fine; x++) {
            float sum = 0;
            for (int d = -reach; d <= reach; d++) sum += across[Math.clamp(y + d, 0, fine - 1) * fine + x];
            out[y * fine + x] = sum / (2 * reach + 1);
        }
        return out;
    }

    /** How far every sample is from the edge of the shape. */
    private static float[] distance(boolean[] mask, int fine) {
        float[] squares = new float[fine * fine];
        for (int i = 0; i < squares.length; i++) squares[i] = mask[i] ? 1e9f : 0;
        float[] line = new float[fine];
        for (int x = 0; x < fine; x++) {
            for (int y = 0; y < fine; y++) line[y] = squares[y * fine + x];
            float[] done = nearest(line);
            for (int y = 0; y < fine; y++) squares[y * fine + x] = done[y];
        }
        for (int y = 0; y < fine; y++) {
            System.arraycopy(squares, y * fine, line, 0, fine);
            System.arraycopy(nearest(line), 0, squares, y * fine, fine);
        }
        for (int i = 0; i < squares.length; i++) squares[i] = (float) Math.sqrt(squares[i]);
        return squares;
    }

    /** Felzenszwalb and Huttenlocher's distance transform, one row. */
    private static float[] nearest(float[] f) {
        int n = f.length, k = 0;
        int[] v = new int[n];
        float[] z = new float[n + 1], d = new float[n];
        z[0] = Float.NEGATIVE_INFINITY;
        z[1] = Float.POSITIVE_INFINITY;
        for (int q = 1; q < n; q++) {
            float s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2 * q - 2 * v[k]);
            while (s <= z[k]) {
                k--;
                s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2 * q - 2 * v[k]);
            }
            v[++k] = q;
            z[k] = s;
            z[k + 1] = Float.POSITIVE_INFINITY;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) k++;
            d[q] = (q - v[k]) * (q - v[k]) + f[v[k]];
        }
        return d;
    }

    // ---- The finished picture ----

    /** Colors every pixel, lets the glowing ones shine on the others, and draws the outline around it all. */
    BufferedImage image() {
        int[] colors = new int[size * size];
        for (int i = 0; i < colors.length; i++) if (material[i] != null) colors[i] = 0xFF000000 | material[i].at(light[i]);
        int[] shone = colors.clone();
        int reach = 4;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            if (material[i] == null || glowing[i]) continue;
            double strongest = 0;
            int from = 0;
            double all = 0;
            for (int dy = -reach; dy <= reach; dy++) for (int dx = -reach; dx <= reach; dx++) {
                int nx = x + dx, ny = y + dy;
                double away = Math.hypot(dx, dy);
                if (nx < 0 || ny < 0 || nx >= size || ny >= size || away > reach || !glowing[ny * size + nx] || material[ny * size + nx] == Palette.WHITE) continue;
                double part = Math.pow(1 - away / (reach + 1), 2);
                all += part;
                if (part > strongest) {
                    strongest = part;
                    from = material[ny * size + nx].tones()[5];
                }
            }
            if (strongest > 0) shone[i] = 0xFF000000 | Palette.screen(colors[i], from, (float) Math.min(0.42, strongest * 0.28 + all * 0.03));
        }
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int i = y * size + x;
            image.setRGB(x, y, material[i] != null ? shone[i] : border(x, y));
        }
        return image;
    }

    /** The outline has the dark color of what it surrounds, a little lighter where the light comes from. */
    private int border(int x, int y) {
        Palette below = near(x, y + 1), right = near(x + 1, y), above = near(x, y - 1), left = near(x - 1, y);
        Palette nearest = above != null ? above : left != null ? left : below != null ? below : right;
        if (nearest == null) return 0;
        boolean lit = above == null && left == null;
        return 0xFF000000 | (lit ? Palette.mix(nearest.outline(), nearest.tones()[0], 0.55f) : nearest.outline());
    }

    private Palette near(int x, int y) {
        return filled(x, y) ? material[y * size + x] : null;
    }
}
