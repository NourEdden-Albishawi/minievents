import javax.imageio.ImageIO;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Draws how the boss armor looks when it's worn. Run from the resource-pack folder:
 *   java tools/DrawArmor.java <vanilla assets/minecraft/equipment/iron.json>
 *
 * The pieces are iron armor with a dye on them, which does nothing in the normal game. This adds a layer to iron armor
 * that the game only draws on dyed pieces, so normal iron armor stays as it is, and so do the pieces without the pack.
 * Every boss has one piece, so all of them fit on the usual two textures.
 */
public class DrawArmor {

    static final int DETAIL = 4; // texture pixels per normal armor pixel, the same as on the bosses

    interface Art { void paint(Sprite s); }

    static BufferedImage sheet() {
        return new BufferedImage(64 * DETAIL, 32 * DETAIL, BufferedImage.TYPE_INT_ARGB);
    }

    /**
     * One side of a box, u, v, w and h in normal armor pixels.
     *
     * @param base    what it's made of (a material of Skin), or "" for nothing
     * @param mirrored for the side opposite of the one that was drawn
     */
    static void side(BufferedImage sheet, int u, int v, int w, int h, String base, boolean mirrored, Shape hole, Art art) {
        int wide = w * DETAIL, high = h * DETAIL, seed = u * 31 + v;
        BufferedImage side = new BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB);
        if (!base.isEmpty()) Skin.paint(side, 0, 0, wide, high, "north", base, "", new float[wide * high], seed);
        Sprite sprite = new Sprite(Math.max(wide, high));
        art.paint(sprite);
        BufferedImage picture = sprite.image();
        boolean[] gone = hole == null ? null : sprite.pixels(hole);
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
            int color = picture.getRGB(x, y);
            if (color >>> 24 == 0) color = side.getRGB(x, y);
            if (gone != null && gone[y * sprite.size + x]) color = 0;
            sheet.setRGB(u * DETAIL + (mirrored ? wide - 1 - x : x), v * DETAIL + y, color);
        }
    }

    /** A shape and its mirror image on a side that's this wide. */
    static Shape both(String path, double wide) {
        java.awt.geom.Area area = new java.awt.geom.Area(Sprite.path(path));
        java.awt.geom.AffineTransform mirror = new java.awt.geom.AffineTransform(-1, 0, 0, 1, wide, 0);
        area.add(new java.awt.geom.Area(mirror.createTransformedShape(Sprite.path(path))));
        return area;
    }

    private static Sprite.Form flat(double tone) { return Sprite.Form.flat(tone); }
    private static Sprite.Form bevel(double width) { return Sprite.Form.bevel(width); }
    private static Sprite.Form round(double width) { return Sprite.Form.round(width); }

    // ---- Frost Warden: helmet. The head is 8x8x8 at 0,0. ----

    /** Ice above, a steel band with rivets around it. The same height on all four sides. */
    private static void dome(Sprite s) {
        s.add("M -9 -9 L 41 -9 L 41 13 L -9 13 Z", Palette.ICE, flat(0.5)).fade(0, 1, 0.2).grain(0.08, 3);
        s.add("M -9 -9 L 9 -9 L 3 11 L -9 11 Z", Palette.ICE, flat(0.62).shadow(0.1)).fade(0, 1, 0.22);
        s.add("M 41 -9 L 24 -9 L 28 11 L 41 11 Z", Palette.ICE, flat(0.42).shadow(0)).fade(0, 1, 0.2);
    }

    private static void band(Sprite s) {
        s.add("M -9 10 L 41 10 L 41 15 L -9 15 Z", Palette.DARK, bevel(1.4).tone(0.55).shine(0.35));
        s.rivets("3,12 28,12", Palette.TITANIUM);
    }

    private static Shape crystal(double x, double top, double bottom, double half) {
        return Sprite.path("M " + (x - half) + " " + bottom + " L " + (x - half * 0.7) + " " + (top + 4) + " L " + x + " " + top + " L " + (x + half * 0.7) + " " + (top + 4) + " L " + (x + half) + " " + bottom + " Z");
    }

    private static void helmet(BufferedImage sheet) {
        side(sheet, 8, 0, 8, 8, "", false, null, s -> {
            s.add("M -9 -9 L 41 -9 L 41 41 L -9 41 Z", Palette.ICE, flat(0.56)).grain(0.1, 5);
            s.add("M -9 -9 L 10 -9 L 5 41 L -9 41 Z", Palette.ICE, flat(0.66).shadow(0.1));
            s.add("M 41 -9 L 22 -9 L 27 41 L 41 41 Z", Palette.ICE, flat(0.46).shadow(0));
            s.add("M 12 -9 L 20 -9 L 19 41 L 13 41 Z", Palette.DARK, bevel(1.6).tone(0.5).shine(0.3));
            for (int y : new int[]{4, 14, 24}) s.add("M 16 " + (y - 4) + " L 18.6 " + y + " L 16 " + (y + 5) + " L 13.4 " + y + " Z", Palette.ICE, bevel(1.2).tone(0.66).shine(0.3));
            s.groove("3,8 8,14", 0.16).groove("28,20 24,27", 0.16);
        });
        Art temple = s -> { // the front is on the right
            s.add("M -9 14 L 41 14 L 41 33 L 27 33 L 23.6 27 L 21 21.4 L 13 21.4 L 9.4 26.6 L -9 26.6 Z", Palette.ICE, bevel(2).tone(0.52).shine(0.3)).fade(0, 1, 0.14).grain(0.1, 7);
            s.groove("4,18 4,24", 0.2).groove("27,18 27,28", 0.2);
            dome(s);
            band(s);
            s.add(crystal(9, 0.5, 17, 2.6), Palette.ICE, bevel(1.6).tone(0.62).shine(0.3));
            s.add(crystal(21.6, 1.5, 17, 2.4), Palette.ICE, bevel(1.6).tone(0.62).shine(0.3));
            s.add(crystal(15.4, -3, 19, 3.2), Palette.ICE, bevel(1.8).tone(0.66).shine(0.35));
            s.add(Sprite.circle(15.4, 15.6, 3.6), Palette.DARK, bevel(1.2).tone(0.55).shine(0.35));
            s.glow(Sprite.circle(15.4, 15.6, 2), Palette.CYAN, 15, 15, 2.6, 1, 0.5);
        };
        side(sheet, 0, 8, 8, 8, "", false, null, temple);
        side(sheet, 16, 8, 8, 8, "", true, null, temple);
        side(sheet, 8, 8, 8, 8, "", false, null, s -> {
            s.add(both("M -9 13 L 5.4 13 L 7.4 17 L 7.4 24.6 L 11.4 31 L 8 41 L -9 41 Z", 32), Palette.ICE, bevel(2).tone(0.54).shine(0.3)).fade(0, 1, 0.14).grain(0.1, 9);
            s.groove("3,19 3,27 6,30", 0.2).groove("28,19 28,27 25,30", 0.2);
            dome(s);
            s.add(both("M 5.6 11 L 4.6 4 L 7.4 0.6 L 10 11 Z", 32), Palette.ICE, bevel(1.6).tone(0.6).shine(0.3));
            s.add(crystal(16, -4, 12, 3.4), Palette.ICE, bevel(1.8).tone(0.66).shine(0.35));
            band(s);
            s.add("M 12 13 L 20 13 L 19.8 20.2 L 17.4 23.4 L 16 26 L 14.6 23.4 L 12.2 20.2 Z", Palette.DARK, bevel(1.3).tone(0.56).shine(0.3));
            s.add("M 16 6 L 20.4 12 L 16 18.4 L 11.6 12 Z", Palette.DARK, bevel(1.2).tone(0.6).shine(0.3));
            s.glow(Sprite.path("M 16 8.4 L 18.6 12 L 16 16 L 13.4 12 Z"), Palette.CYAN, 15.2, 11, 3.6, 1, 0.5);
            s.sparkle("15,10");
        });
        side(sheet, 24, 8, 8, 8, "", false, null, s -> {
            s.add("M -9 14 L 41 14 L 41 26.6 L 23 26.6 L 20 30 L 12 30 L 9 26.6 L -9 26.6 Z", Palette.ICE, bevel(2).tone(0.5).shine(0.25)).fade(0, 1, 0.14).grain(0.1, 8);
            s.groove("7,18 7,24", 0.2).groove("24,18 24,24", 0.2);
            dome(s);
            s.add(both("M 5.6 11 L 4.6 4 L 7.4 0.6 L 10 11 Z", 32), Palette.ICE, bevel(1.6).tone(0.58).shine(0.3));
            band(s);
            s.add("M 13 -4 L 19 -4 L 18.4 24 L 16 28 L 13.6 24 Z", Palette.DARK, bevel(1.5).tone(0.52).shine(0.3));
            for (int y : new int[]{2, 11, 20}) s.add("M 16 " + (y - 3) + " L 18 " + y + " L 16 " + (y + 4) + " L 14 " + y + " Z", Palette.ICE, bevel(1.1).tone(0.66).shine(0.3));
        });
    }

    // ---- Titan: chestplate. The body is 8x12x4 at 16,16, the arms are 4x12x4 at 40,16. ----

    private static void belt(Sprite s, double wide) {
        s.add("M -9 38 L 57 38 L 57 43.4 L -9 43.4 Z", Palette.GOLD, bevel(1.4).tone(0.54).shine(0.3));
        s.add("M -9 43 L 57 43 L 57 57 L -9 57 Z", Palette.DARK, flat(0.3));
        for (double x = 0; x < wide; x += 8) s.add("M " + (x + 0.6) + " 43.4 L " + (x + 7.4) + " 43.4 L " + (x + 7.4) + " 57 L " + (x + 0.6) + " 57 Z", Palette.TITANIUM, bevel(1.2).tone(0.44));
    }

    private static void chestplate(BufferedImage sheet) {
        side(sheet, 20, 16, 8, 4, "plate", false, null, s -> s.add(both("M 4 -9 L 10 -9 L 12 25 L 6 25 Z", 32), Palette.GOLD, bevel(1.2).tone(0.54).shine(0.3)));
        side(sheet, 28, 16, 8, 4, "dark", false, null, s -> { });
        side(sheet, 20, 20, 8, 12, "dark", false, Sprite.path("M 10.4 -1 L 21.6 -1 L 19.6 4 L 12.4 4 Z"), s -> {
            // Belly: three steel plates in front of the dark frame
            for (int i = 0; i < 3; i++) {
                double y = 22.4 + i * 5.2, in = 3 + i * 0.8;
                s.add(both("M 16 " + (y + 2.4) + " L " + in + " " + y + " L " + (in + 0.6) + " " + (y + 3.8) + " L 16 " + (y + 6.6) + " Z", 32), Palette.TITANIUM, bevel(1.1).tone(0.5 - i * 0.03).shine(0.2));
            }
            belt(s, 32);
            s.add("M 12 36.6 L 20 36.6 L 21.4 40.6 L 16 46.4 L 10.6 40.6 Z", Palette.GOLD, bevel(1.4).tone(0.58).shine(0.35));
            s.add("M 14 38.6 L 18 38.6 L 18.6 40.6 L 16 43.4 L 13.4 40.6 Z", Palette.DARK, flat(0.3));
            // Chest
            s.add(both("M 16 6.4 L 9.8 0.4 L 8.6 -9 L -9 -9 L -9 19 L 5 23.6 L 16 23.6 Z", 32), Palette.TITANIUM, bevel(2).tone(0.58).shine(0.3)).streaks(1, 0.15, 0.1, 4);
            s.groove("3,5 3,15 8,20", 0.26).groove("28,5 28,15 23,20", 0.26);
            s.rivets("1,2 28,2 1,17 28,17", Palette.TITANIUM);
            s.add(both("M 16 5 L 10.4 -0.4 L 7.6 -0.4 L 8.2 2.6 L 16 9.4 Z", 32), Palette.GOLD, bevel(1.1).tone(0.56).shine(0.3));
            // The core, with lines that run to the shoulders
            s.vein("9,14 6,14 4,11 0,11", Palette.CYAN, 0.62).vein("22,14 25,14 27,11 31,11", Palette.CYAN, 0.62);
            s.vein("10,18 7,18 5,20", Palette.CYAN, 0.5).vein("21,18 24,18 26,20", Palette.CYAN, 0.5);
            s.add("M 12.6 8.6 L 19.4 8.6 L 22.8 12 L 22.8 17.6 L 19.4 21 L 12.6 21 L 9.2 17.6 L 9.2 12 Z", Palette.DARK, bevel(1.6).tone(0.52).shine(0.35));
            s.glow(Sprite.path("M 13.8 11 L 18.2 11 L 20.4 13.2 L 20.4 16.4 L 18.2 18.6 L 13.8 18.6 L 11.6 16.4 L 11.6 13.2 Z"), Palette.CYAN, 15.2, 14, 5, 1, 0.42);
            s.sparkle("14,13 15,13");
        });
        side(sheet, 32, 20, 8, 12, "dark", false, null, s -> {
            belt(s, 32);
            s.add(both("M -9 -9 L 11 -9 L 11 5 L 8 10 L 8 21 L 5 25 L -9 25 Z", 32), Palette.TITANIUM, bevel(1.8).tone(0.54).shine(0.25)).streaks(0, 1, 0.1, 6);
            s.rivets("2,3 27,3 2,20 27,20", Palette.TITANIUM);
            s.add(both("M -9 6 L 7 6 L 7 9.6 L -9 9.6 Z", 32), Palette.GOLD, bevel(1.1).tone(0.54).shine(0.3));
            for (int y = 0; y < 38; y += 5) s.add("M 13 " + (y + 0.4) + " L 19 " + (y + 0.4) + " L 18.4 " + (y + 4.6) + " L 13.6 " + (y + 4.6) + " Z", Palette.TITANIUM, bevel(1.1).tone(0.46).shine(0.2));
            s.add(both("M 8.8 12 L 12 12 L 12 33 L 8.8 33 Z", 32), Palette.DARK, bevel(1).tone(0.6));
            s.glow(both("M 9.8 13.4 L 11.2 13.4 L 11.2 31.6 L 9.8 31.6 Z", 32), Palette.CYAN, 16, 21, 13, 0.95, 0.45);
        });
        Art ribs = s -> {
            belt(s, 16);
            s.add("M -9 -9 L 25 -9 L 25 12 L 8 15.4 L -9 12 Z", Palette.TITANIUM, bevel(1.8).tone(0.5).shine(0.2));
            for (int i = 0; i < 3; i++) {
                double y = 17.4 + i * 6.6;
                s.add("M -9 " + y + " L 8 " + (y + 2.4) + " L 25 " + y + " L 25 " + (y + 4) + " L 8 " + (y + 6.4) + " L -9 " + (y + 4) + " Z", Palette.TITANIUM, bevel(1.1).tone(0.46).shine(0.2));
            }
        };
        side(sheet, 16, 20, 4, 12, "dark", false, null, ribs);
        side(sheet, 28, 20, 4, 12, "dark", false, null, ribs);
        // Shoulders, and a plate on the upper arm. Below it the arm stays free.
        side(sheet, 44, 16, 4, 4, "", false, null, s -> {
            s.add("M -9 -9 L 25 -9 L 25 25 L -9 25 Z", Palette.TITANIUM, flat(0.62)).streaks(1, 0.2, 0.1, 7);
            s.add("M 3 3 L 13 3 L 13 13 L 3 13 Z", Palette.TITANIUM, bevel(1.6).tone(0.64).shine(0.3));
            s.rivets("7,7", Palette.GOLD);
        });
        for (int u : new int[]{40, 44, 48, 52}) side(sheet, u, 20, 4, 12, "", false, null, s -> {
            s.add("M -9 17 L 25 17 L 25 27 L -9 27 Z", Palette.DARK, flat(0.34));
            s.groove("0,20 15,20", 0.2).groove("0,24 15,24", 0.2);
            s.add("M 1 24.4 L 15 24.4 L 15 31 L 12 34.6 L 4 34.6 L 1 31 Z", Palette.TITANIUM, bevel(1.4).tone(0.5).shine(0.25));
            s.add("M -9 -9 L 25 -9 L 25 17 L -9 17 Z", Palette.TITANIUM, round(5).tone(0.56).shine(0.3)).fade(0, 1, 0.16).streaks(1, 0.2, 0.08, 9);
            s.add("M -9 14.4 L 25 14.4 L 25 18.8 L -9 18.8 Z", Palette.GOLD, bevel(1.3).tone(0.55).shine(0.3));
            s.groove("2,4 13,4", 0.2);
            s.rivets("1,1 13,1 1,11 13,11", Palette.TITANIUM);
            if (u == 40) s.vein("7,6 10,9 7,12 4,9 7,6", Palette.CYAN, 0.6).vein("7,8 7,10", Palette.CYAN, 0.85);
        });
    }

    // ---- Beastmaster: boots. The legs are 4x12x4 at 0,16. ----

    private static void boots(BufferedImage sheet) {
        side(sheet, 8, 16, 4, 4, "dark", false, null, s -> { });
        for (int u : new int[]{0, 4, 8, 12}) side(sheet, u, 20, 4, 12, "", false, null, s -> {
            boolean front = u == 4;
            s.add("M -9 22 L 25 22 L 25 57 L -9 57 Z", Palette.LEATHER, flat(0.5)).fade(0, 1, 0.2).grain(0.14, u + 6);
            s.groove(front ? "3,39 8,37 12,39" : "2,38 13,40", 0.2);
            s.add("M -9 44 L 25 44 L 25 57 L -9 57 Z", Palette.DARK, bevel(1.2).tone(0.42));
            // Straps, with the buckle in front
            s.add("M -9 31 L 25 31 L 25 35.4 L -9 35.4 Z", Palette.LEATHER, bevel(1.1).tone(0.26).shadow(0.24));
            for (int x = 1; x < 16; x += 4) s.line(x + ",33 " + (x + 1) + ",33", 0.3);
            if (front) {
                s.add("M 4 29.4 L 12 29.4 L 12 37 L 4 37 Z", Palette.GOLD, bevel(1.2).tone(0.58).shine(0.4));
                s.glow(Sprite.path("M 6.4 31.6 L 9.6 31.6 L 9.6 34.8 L 6.4 34.8 Z"), Palette.GREEN, 7.6, 32.6, 2.4, 0.9, 0.5);
                for (double x : new double[]{0.4, 5.6, 10.8}) s.add("M " + x + " 40.6 L " + (x + 4.4) + " 40.6 L " + (x + 3.6) + " 45 L " + (x + 2.2) + " 48.4 L " + (x + 0.8) + " 45 Z", Palette.BONE, bevel(1.2).tone(0.68).shadow(0.3));
            }
            // Fur, with a ragged hem
            s.add("M -9 19 L -2 18 L 0.6 16.4 L 3 18.6 L 5.4 15.6 L 8 18.2 L 10.6 16 L 13 18.4 L 15.6 16.4 L 25 19 L 25 27 L 14.6 30.6 L 12.4 27.4 L 9.8 31.2 L 7.4 27.6 L 5 30.8 L 2.6 27.4 L 0 30.4 L -9 27 Z",
                    Palette.BONE, round(3).tone(0.54).shadow(0.26)).streaks(0.1, 1, 0.36, u + 12);
        });
    }

    // ---- Blood Reaver: leggings, on their own texture. ----

    private static void leggings(BufferedImage sheet) {
        side(sheet, 4, 16, 4, 4, "crimson", false, null, s -> { });
        for (int u : new int[]{16, 20, 28, 32}) {
            int w = u == 16 || u == 28 ? 4 : 8;
            side(sheet, u, 20, w, 12, "", false, null, s -> {
                s.add("M -9 35 L 57 35 L 57 57 L -9 57 Z", Palette.BLOOD, flat(0.46)).fade(0, 1, 0.16);
                for (int x = 3; x < w * 4; x += 6) s.groove(x + ",38 " + x + ",47", 0.2);
                s.add("M -9 27.4 L 57 27.4 L 57 36.6 L -9 36.6 Z", Palette.DARK, bevel(1.6).tone(0.54).shine(0.3));
                StringBuilder studs = new StringBuilder();
                for (int x = 3; x < w * 4 - 2; x += 6) if (u != 20 || Math.abs(x - 15) > 5) studs.append(x).append(",31 ");
                s.rivets(studs.toString(), Palette.GOLD);
                if (u == 20) {
                    s.add("M 16 24.6 L 22.6 32 L 16 40.4 L 9.4 32 Z", Palette.GOLD, bevel(1.5).tone(0.56).shine(0.4));
                    s.glow(Sprite.path("M 16 27.8 L 19.4 32 L 16 36.6 L 12.6 32 Z"), Palette.RED, 15.2, 31, 4.4, 0.9, 0.42);
                    s.sparkle("15,30");
                }
            });
        }
        for (int u : new int[]{0, 4, 8, 12}) side(sheet, u, 20, 4, 12, "", false, null, s -> {
            boolean front = u == 4;
            s.add("M -9 -9 L 25 -9 L 25 42 L -9 42 Z", Palette.DARK, flat(0.3));
            s.add("M -9 -9 L 25 -9 L 25 13 L 12.4 15 L 8 18 L 3.6 15 L -9 13 Z", Palette.BLOOD, round(4).tone(0.54).shine(0.3)).fade(0, 1, 0.16).streaks(0.1, 1, 0.1, u + 3);
            s.groove("2,3 8,8 13,3", 0.26).groove("2,8 8,13 13,8", 0.26);
            s.add("M -9 27 L 25 27 L 25 41 L 12 41 L 8 38.4 L 4 41 L -9 41 Z", Palette.BLOOD, bevel(1.8).tone(0.5).shine(0.25)).streaks(0.1, 1, 0.1, u + 5);
            s.groove("4,31 4,37", 0.24).groove("11,31 11,37", 0.24);
            if (front) {
                s.add("M 8 13.4 L 15.4 18.8 L 13.4 26 L 8 30.6 L 2.6 26 L 0.6 18.8 Z", Palette.DARK, bevel(1.7).tone(0.6).shine(0.4));
                s.add("M 8 14.6 L 10.4 21 L 8 27.4 L 5.6 21 Z", Palette.BONE, bevel(1.3).tone(0.66).shine(0.2));
                s.vein("3,21 4,22", Palette.RED, 0.6).vein("12,21 11,22", Palette.RED, 0.6);
            } else {
                s.add("M -9 18.4 L 25 18.4 L 25 25.6 L -9 25.6 Z", Palette.DARK, bevel(1.4).tone(0.5).shine(0.25));
                s.rivets("3,21 11,21", Palette.GOLD);
            }
        });
    }

    public static void main(String[] args) throws Exception {
        BufferedImage outer = sheet(), legs = sheet();
        helmet(outer);
        chestplate(outer);
        boots(outer);
        leggings(legs);
        Path assets = Path.of("pack", "assets");
        png(outer, assets.resolve("jfg/textures/entity/equipment/humanoid/boss_armor.png"));
        png(legs, assets.resolve("jfg/textures/entity/equipment/humanoid_leggings/boss_armor.png"));

        String iron = Files.readString(Path.of(args[0]));
        for (String layer : new String[]{"humanoid", "humanoid_leggings"}) {
            String key = "\"" + layer + "\": [";
            int end = iron.indexOf(']', iron.indexOf(key));
            if (!iron.contains(key)) throw new IllegalStateException("no " + layer + " in " + args[0]);
            // "dyeable" without a color for undyed armor: the game skips it there.
            iron = iron.substring(0, end).stripTrailing() + ",\n      {\n        \"dyeable\": {},\n        \"texture\": \"jfg:boss_armor\"\n      }\n    " + iron.substring(end);
        }
        Files.createDirectories(assets.resolve("minecraft/equipment"));
        Files.writeString(assets.resolve("minecraft/equipment/iron.json"), iron.strip() + "\n");
        System.out.println("worn armor done");
    }

    static void png(BufferedImage image, Path path) throws Exception {
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "png", path.toFile());
    }
}
