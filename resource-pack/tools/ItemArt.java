import java.awt.Shape;
import java.util.LinkedHashMap;
import java.util.Map;

/** How every boss item and every face in the summoning menu is painted: 32x32, light from the top left. */
final class ItemArt {

    interface Art { void paint(Sprite s); }

    static final Map<String, Art> ITEMS = new LinkedHashMap<>(), FACES = new LinkedHashMap<>();

    static {
        ITEMS.put("titans_heart", ItemArt::titansHeart);
        ITEMS.put("titanium_plating", ItemArt::titaniumPlating);
        ITEMS.put("titanium_scrap", ItemArt::titaniumScrap);
        ITEMS.put("summoning_eye", ItemArt::summoningEye);
        ITEMS.put("titan_helmet", ItemArt::wardenHelmet);
        ITEMS.put("titan_chestplate", ItemArt::titanChestplate);
        ITEMS.put("titan_leggings", ItemArt::reaverLeggings);
        ITEMS.put("titan_boots", ItemArt::beastmasterBoots);
        ITEMS.put("frost_ember", ItemArt::ember);
        ITEMS.put("frozen_core", ItemArt::frozenCore);
        ITEMS.put("frost_shard", ItemArt::frostShard);
        ITEMS.put("frost_lantern", ItemArt::frostLantern);
        ITEMS.put("bloodstone", ItemArt::bloodstone);
        ITEMS.put("blood_shard", ItemArt::bloodShard);
        ITEMS.put("reavers_whetstone", ItemArt::whetstone);
        ITEMS.put("beast_heart", ItemArt::beastHeart);
        ITEMS.put("thick_hide", ItemArt::thickHide);
        ITEMS.put("hunters_charm", ItemArt::huntersCharm);
        ITEMS.put("beast_whistle", ItemArt::beastWhistle);
        FACES.put("titan", ItemArt::titan);
        FACES.put("frost_warden", ItemArt::frostWarden);
        FACES.put("blood_reaver", ItemArt::bloodReaver);
        FACES.put("beastmaster", ItemArt::beastmaster);
    }

    static Sprite draw(Art art) {
        Sprite sprite = new Sprite(32);
        art.paint(sprite);
        return sprite;
    }

    private static Sprite.Form flat(double tone) { return Sprite.Form.flat(tone); }
    private static Sprite.Form bevel(double width) { return Sprite.Form.bevel(width); }
    private static Sprite.Form round(double width) { return Sprite.Form.round(width); }

    // ---- Titan ----

    private static void titansHeart(Sprite s) {
        s.add(s.both("M 16 6.8 C 14.4 3.6 11.4 1.4 8.4 1.4 C 4.2 1.4 1.2 4.8 1.2 9.6 C 1.2 17.2 8.8 23.4 16 30.6 Z"), Palette.TITANIUM, round(4).tone(0.5).shine(0.4));
        s.add(s.both("M 16 10.8 C 14.4 7.4 11.8 5.2 9 5.2 C 6.4 5.2 4.8 7.2 4.8 10 C 4.8 15.6 10.8 20.4 16 25.8 Z"), Palette.DARK, bevel(1).tone(0.4).depth(-0.7).shadow(0));
        // Plates between the edge and the core
        s.add(s.both("M 14.6 9.6 C 13.2 7.2 11.4 6.2 9.4 6.2 L 8.6 9.4 L 11 11.6 Z"), Palette.TITANIUM, bevel(1).tone(0.6));
        s.add(s.both("M 7.6 6.6 C 6.2 7.2 5.8 8.6 5.8 10.2 C 5.8 12.4 7 14.6 8.4 16.4 L 10 14.6 L 10 12.6 L 7.4 10 Z"), Palette.TITANIUM, bevel(1).tone(0.5));
        s.add(s.both("M 9.4 17.4 C 11.4 19.8 13.8 22 15.4 23.6 L 15.4 21.4 L 11.6 16.6 Z"), Palette.TITANIUM, bevel(1).tone(0.42));
        s.add(Sprite.circle(16, 14.2, 6), Palette.TITANIUM, bevel(1.2).tone(0.55).shine(0.4));
        s.add(Sprite.circle(16, 14.2, 4.6), Palette.DARK, flat(0.05));
        s.glow(Sprite.circle(16, 14.2, 3.6), Palette.CYAN, 15.4, 13.6, 4, 1, 0.42);
        s.sparkle("14,12");
        s.rivets("3,7 27,7 7,19 23,19 15,26", Palette.TITANIUM);
        s.vein("16,6 16,8", Palette.CYAN, 0.55).vein("15,7 15,8", Palette.CYAN, 0.7);
    }

    private static void titaniumPlating(Sprite s) {
        s.add("M 5 3 L 29 3 L 31 5 L 31 29 L 29 31 L 5 31 L 3 29 L 3 5 Z", Palette.DARK, bevel(1.5).tone(0.4));
        s.add("M 3.5 1 L 27.5 1 L 29 2.5 L 29 27.5 L 27.5 29 L 2.5 29 L 1 27.5 L 1 2.5 Z", Palette.TITANIUM, bevel(1.6).tone(0.64).shine(0.2)).streaks(1, -1, 0.09, 5);
        // A sunken field with four triangles around the core
        s.add("M 5 5 L 25 5 L 25 25 L 5 25 Z", Palette.DARK, bevel(1).tone(0.42).depth(-0.8).shadow(0));
        s.add("M 7.4 6 L 22.6 6 L 18.4 10.4 L 11.6 10.4 Z", Palette.TITANIUM, bevel(1).tone(0.62));
        s.add("M 6 7.4 L 10.4 11.6 L 10.4 18.4 L 6 22.6 Z", Palette.TITANIUM, bevel(1).tone(0.52));
        s.add("M 24 7.4 L 19.6 11.6 L 19.6 18.4 L 24 22.6 Z", Palette.TITANIUM, bevel(1).tone(0.4));
        s.add("M 7.4 24 L 22.6 24 L 18.4 19.6 L 11.6 19.6 Z", Palette.TITANIUM, bevel(1).tone(0.34));
        s.vein("6,6 9,9", Palette.CYAN, 0.42).vein("23,6 20,9", Palette.CYAN, 0.42).vein("6,23 9,20", Palette.CYAN, 0.42).vein("23,23 20,20", Palette.CYAN, 0.42);
        s.add("M 12 8.5 L 18 8.5 L 21.5 12 L 21.5 18 L 18 21.5 L 12 21.5 L 8.5 18 L 8.5 12 Z", Palette.DARK, bevel(1.4).tone(0.55).shine(0.4));
        s.add("M 13 10.6 L 17 10.6 L 19.4 13 L 19.4 17 L 17 19.4 L 13 19.4 L 10.6 17 L 10.6 13 Z", Palette.DARK, flat(0));
        s.glow(Sprite.path("M 13.4 11.6 L 16.6 11.6 L 18.4 13.4 L 18.4 16.6 L 16.6 18.4 L 13.4 18.4 L 11.6 16.6 L 11.6 13.4 Z"), Palette.CYAN, 14.4, 14.4, 4.4, 1, 0.45);
        s.sparkle("13,13");
        s.rivets("2,2 26,2 2,26 26,26 14,2 2,14 26,14 14,26", Palette.TITANIUM);
        s.line("20,3 22,3", -0.2).line("8,27 10,27", -0.2).line("27,20 27,22", -0.2).line("3,8 3,10", -0.16);
    }

    private static void titaniumScrap(Sprite s) {
        // A torn sheet of metal, lying flat
        s.add("M 15 14.4 L 20.4 13.4 L 21.6 10.4 L 26 10.4 L 25.6 8.4 L 30 6 L 30 8.6 L 27 10.4 L 26.6 13 L 22.6 13 L 21.4 16 L 15 17.2 Z", Palette.TITANIUM, flat(0.08));
        s.add("M 3 8 L 15 14.4 L 15 17.2 L 3 10.8 Z", Palette.TITANIUM, flat(0.34).shadow(0));
        s.add("M 3 8 L 17.4 1.4 L 30 6 L 25.6 8.4 L 26 10.4 L 21.6 10.4 L 20.4 13.4 L 15 14.4 Z", Palette.TITANIUM, bevel(0.8).tone(0.74).depth(0.5).shadow(0)).fade(1, 0.2, 0.2);
        s.groove("9,6 20,11", 0.3).rivets("6,7 16,3 15,11", Palette.TITANIUM);
        s.vein("20,5 23,6", Palette.CYAN, 0.45).vein("24,7 25,7", Palette.CYAN, 0.7);
        // A gear with a missing tooth
        java.awt.geom.Area gear = new java.awt.geom.Area(Sprite.circle(23, 23.6, 5));
        for (int i = 0; i < 7; i++) gear.add(new java.awt.geom.Area(Sprite.turned(Sprite.box(21.7, 16.4, 24.3, 20), 45 * i, 23, 23.6)));
        gear.subtract(new java.awt.geom.Area(Sprite.circle(23, 23.6, 1.9)));
        s.add(Sprite.moved(gear, 0, 1.2), Palette.DARK, flat(0.16).shadow(0));
        s.add(gear, Palette.TITANIUM, bevel(1).tone(0.56).shine(0.3).shadow(0));
        // A bolt
        s.add("M 8 21.6 L 15 26 L 13.2 29.4 L 6 25 Z", Palette.TITANIUM, round(1.8).tone(0.46).shadow(0));
        s.line("10,22 8,26", -0.34).line("12,23 10,27", -0.34).line("14,25 12,28", -0.34);
        s.add("M 5.4 17.4 L 9.6 20 L 6.6 27 L 2.4 25 L 1.2 21.4 Z", Palette.TITANIUM, bevel(1).tone(0.4));
        s.add("M 5.4 17.4 L 7.6 18.8 L 4.4 26 L 2.4 25 L 1.2 21.4 Z", Palette.TITANIUM, bevel(0.8).tone(0.76).shadow(0));
    }

    // ---- All of them ----

    private static void summoningEye(Sprite s) {
        s.add(Sprite.circle(16, 16, 14.6), Palette.DARK, round(3.6).tone(0.5).shine(0.45));
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(22.5 + 45 * i), c = Math.cos(angle), n = Math.sin(angle);
            s.groove(at(16 + 10.4 * c) + "," + at(16 + 10.4 * n) + " " + at(16 + 13 * c) + "," + at(16 + 13 * n), 0.3);
        }
        s.add(Sprite.circle(16, 16, 10), Palette.GOLD, bevel(1).tone(0.45).shine(0.4));
        s.add(Sprite.circle(16, 16, 9), Palette.DARK, flat(0));
        s.glow(Sprite.circle(16, 16, 8.4), Palette.EMBER, 16, 16, 8.6, 0.98, 0.18);
        s.each((x, y, v) -> { // fibers around the pupil, and the shadow of the ring above
            double dx = x + 0.5 - 16, dy = y + 0.5 - 16, angle = Math.atan2(dy, dx);
            float fiber = Palette.noise((int) Math.floor(angle * 5.4), 3, 8) - 0.5f;
            return v + (float) (fiber * 0.34 * Math.min(1, Math.hypot(dx, dy) / 5)) - (float) Math.max(0, -dy - 4) * 0.09f;
        });
        s.add(Sprite.path("M 16 8.6 C 19 12.4 19 19.6 16 23.4 C 13 19.6 13 12.4 16 8.6 Z"), Palette.EMBER, flat(0));
        s.add(Sprite.path("M 16 9.6 C 17.8 13 17.8 19 16 22.4 C 14.2 19 14.2 13 16 9.6 Z"), Palette.DARK, flat(0));
        s.sparkle("12,11 13,11 12,12 20,20");
        gem(s, 16, 3.2, Palette.WHITE);
        gem(s, 3.2, 16, Palette.RED);
        gem(s, 28.8, 16, Palette.ICE);
        gem(s, 16, 28.8, Palette.GREEN);
    }

    private static int at(double pixel) {
        return (int) Math.floor(pixel);
    }

    private static void gem(Sprite s, double x, double y, Palette colors) {
        s.add(Sprite.circle(x, y, 3.1), Palette.GOLD, bevel(1).tone(0.5).shadow(0.25));
        s.add(Sprite.circle(x, y, 2.1), colors, round(2).tone(0.55));
        s.sparkle((at(x) - 1) + "," + (at(y) - 1));
    }

    // ---- Armor, one piece per boss ----

    private static void wardenHelmet(Sprite s) {
        // The opening, with two cold lights in it
        s.add(s.both("M 16 12 L 7.4 12 L 7.4 25 L 10.4 27.6 L 16 27.6 Z"), Palette.CLOTH, flat(0.02));
        s.vein("11,17 12,17", Palette.CYAN, 0.8).vein("19,17 20,17", Palette.CYAN, 0.8).vein("10,17 10,17", Palette.CYAN, 0.45).vein("21,17 21,17", Palette.CYAN, 0.45);
        // Crystals behind the dome
        s.add(s.both("M 4.6 11 L 3.2 2.4 L 9.6 7.4 Z"), Palette.ICE, bevel(1.6).tone(0.6).shine(0.3));
        s.add("M 12.4 8 L 16 0.8 L 19.6 8 Z", Palette.ICE, bevel(1.8).tone(0.62).shine(0.3));
        s.add(s.both("M 16 5.6 C 9.4 5.6 4.4 8.6 4.4 15.4 L 4.4 27 L 8.6 30.2 L 10.6 28.6 L 10.6 21 L 8.6 18.8 L 8.6 14.6 L 16 14.6 Z"), Palette.ICE, round(4).tone(0.52).shine(0.35)).grain(0.12, 11);
        s.groove("6,22 6,27", 0.2).groove("25,22 25,27", 0.2).groove("10,8 8,11", 0.18).groove("21,8 23,11", 0.18);
        // Steel band, nose guard and the stone on the forehead
        s.add(s.both("M 16 11.6 L 4 12.6 L 4 15.8 L 16 15 Z"), Palette.DARK, bevel(1.2).tone(0.55).shine(0.4));
        s.add("M 14.4 14 L 17.6 14 L 17 22.4 L 16 24 L 15 22.4 Z", Palette.DARK, bevel(1).tone(0.55).shine(0.3));
        s.rivets("5,13 25,13", Palette.TITANIUM);
        s.add("M 16 8.8 L 19 12.6 L 16 17 L 13 12.6 Z", Palette.DARK, bevel(1).tone(0.6));
        s.glow(Sprite.path("M 16 10.4 L 17.9 12.7 L 16 15.4 L 14.1 12.7 Z"), Palette.CYAN, 15.4, 12, 3, 1, 0.55);
        s.line("16,2 16,7", 0.25).line("4,4 6,8", 0.2);
        s.sparkle("9,8");
    }

    private static void titanChestplate(Sprite s) {
        s.add(s.both("M 11 6 L 16 8 L 16 30.4 L 8.4 30.4 L 7 27 L 6.6 12 Z"), Palette.TITANIUM, bevel(1.6).tone(0.54));
        s.add(s.both("M 16 5 L 11 3 L 9.6 5 L 11 9 L 16 11.4 Z"), Palette.DARK, flat(0.12));
        // Belly: dark, with steel plates
        s.add(s.both("M 16 19.4 L 8 18.4 L 8.4 28.6 L 16 30 Z"), Palette.DARK, flat(0.3));
        s.add(s.both("M 16 21 L 9.4 20 L 9.6 22.6 L 16 23.8 Z"), Palette.TITANIUM, bevel(1).tone(0.5));
        s.add(s.both("M 16 24.6 L 9.8 23.4 L 10 25.8 L 16 27.2 Z"), Palette.TITANIUM, bevel(1).tone(0.44));
        s.add(s.both("M 16 28 L 7.8 26.8 L 8.6 30.6 L 16 30.6 Z"), Palette.GOLD, bevel(1).tone(0.5).shine(0.3));
        // Chest
        s.add(s.both("M 16 8.6 L 10 5.6 L 6.8 10 L 7 18.4 L 12 20.4 L 16 20.4 Z"), Palette.TITANIUM, bevel(1.8).tone(0.6).shine(0.3)).streaks(1, 0.2, 0.12, 2);
        s.groove("9,11 11,16 10,18", 0.24).groove("22,11 20,16 21,18", 0.24);
        // Shoulders
        s.add(s.both("M 10 3 L 5 1.4 L 1.2 5.4 L 1.2 12.6 L 6.6 14.6 L 9.6 10.4 Z"), Palette.TITANIUM, round(3.4).tone(0.54).shine(0.4));
        s.add(s.both("M 1.2 11.4 L 6.6 13.2 L 9.8 8.8 L 10.4 10.4 L 6.8 15.4 L 1.2 13.4 Z"), Palette.GOLD, bevel(1).tone(0.55).shine(0.3));
        s.rivets("3,8 27,8", Palette.TITANIUM);
        s.groove("4,4 7,5", 0.16).groove("27,4 24,5", 0.16);
        // Core
        s.add("M 13.4 9.4 L 18.6 9.4 L 21.6 12.4 L 21.6 16.8 L 18.6 19.8 L 13.4 19.8 L 10.4 16.8 L 10.4 12.4 Z", Palette.DARK, bevel(1.4).tone(0.5).shine(0.3));
        s.glow(Sprite.path("M 14.2 11.4 L 17.8 11.4 L 19.6 13.2 L 19.6 16 L 17.8 17.8 L 14.2 17.8 L 12.4 16 L 12.4 13.2 Z"), Palette.CYAN, 15.4, 14, 4.4, 1, 0.45);
        s.sparkle("14,13");
    }

    private static void reaverLeggings(Sprite s) {
        Shape legs = s.both("M 5.4 4 L 16 4 L 16 9 L 14.2 11.4 L 13.8 30.2 L 5.2 30.2 L 4 16 Z");
        s.add(legs, Palette.DARK, bevel(1.4).tone(0.3));
        // Thighs, knees and shins
        s.add(s.both("M 5 7.4 L 14.8 7.4 L 13.6 11 L 13.4 15.6 L 9.4 17.8 L 4.4 15.4 Z"), Palette.BLOOD, round(3.4).tone(0.52).shine(0.35));
        s.groove("6,11 9,14 12,11", 0.24).groove("25,11 22,14 19,11", 0.24);
        s.add(s.both("M 5.8 20.6 L 13.4 20.6 L 13.2 28.4 L 9.4 30.2 L 6 28.4 Z"), Palette.BLOOD, bevel(1.8).tone(0.5).shine(0.25));
        s.groove("9,24 9,28", 0.24).groove("22,24 22,28", 0.24);
        s.add(s.both("M 9.2 14 L 13.8 17.4 L 12.4 21.4 L 9.2 23.8 L 5.6 21.4 L 4 17.4 Z"), Palette.DARK, bevel(1.4).tone(0.58).shine(0.4));
        s.add(s.both("M 9.2 14.6 L 10.6 18.6 L 9.2 22 L 7.6 18.6 Z"), Palette.BONE, bevel(1).tone(0.62).shine(0.2));
        // Belt with the blood gem
        s.add(s.both("M 4.6 1.4 L 16 1.4 L 16 7.8 L 4.4 7 Z"), Palette.DARK, bevel(1.4).tone(0.55).shine(0.3));
        s.rivets("6,3 9,3 21,3 24,3", Palette.GOLD);
        s.add(Sprite.path("M 16 0.8 L 20 4.4 L 16 9.2 L 12 4.4 Z"), Palette.GOLD, bevel(1.1).tone(0.55).shine(0.4));
        s.glow(Sprite.path("M 16 2.6 L 18.2 4.6 L 16 7.2 L 13.8 4.6 Z"), Palette.RED, 15.4, 4, 3, 0.85, 0.45);
        s.sparkle("15,3");
    }

    private static void beastmasterBoots(Sprite s) {
        s.add(s.both("M 4.8 9 L 13.6 9 L 13.6 27.8 L 1.4 27.8 L 1.4 24 L 4.6 20.6 Z"), Palette.LEATHER, round(3).tone(0.5).shine(0.12)).grain(0.14, 6);
        s.groove("5,24 8,22", 0.18).groove("26,24 23,22", 0.18);
        // Sole and claws
        s.add(s.both("M 1.2 27 L 14 27 L 14 30 L 1.2 30 Z"), Palette.DARK, bevel(1).tone(0.4));
        for (double x : new double[]{0.8, 4.8, 8.8}) s.add(s.both("M " + x + " 25.4 L " + (x + 2.9) + " 25.4 L " + (x + 2.4) + " 29 L " + (x + 0.4) + " 31.4 Z"), Palette.BONE, bevel(1).tone(0.7).shadow(0.3));
        // Straps and buckles
        s.add(s.both("M 4.6 14.6 L 13.8 14.6 L 13.8 17.8 L 4.4 17.8 Z"), Palette.LEATHER, bevel(1).tone(0.28).shadow(0.24));
        s.add(s.both("M 6.8 13.4 L 11.8 13.4 L 11.8 19 L 6.8 19 Z"), Palette.GOLD, bevel(1).tone(0.6).shine(0.4));
        s.add(s.both("M 8.2 15 L 10.4 15 L 10.4 17.4 L 8.2 17.4 Z"), Palette.LEATHER, flat(0.1));
        s.ink("7,16 9,16", Palette.GOLD, 0.8).ink("24,16 22,16", Palette.GOLD, 0.5);
        // Fur
        Shape fur = s.both("M 3.2 4.6 L 4.4 2.6 L 6 3.6 L 7.6 1.8 L 9.4 3.2 L 11.4 1.8 L 12.6 3.4 L 14.6 3 L 15 9.4 L 13.6 11.8 L 12.2 10 L 10.6 12.8 L 8.8 10.4 L 7 12.8 L 5.6 10.2 L 3.8 11.8 Z");
        s.add(fur, Palette.BONE, round(3).tone(0.55).shadow(0.24)).streaks(0.1, 1, 0.34, 12);
    }

    // ---- Frost Warden ----

    private static void ember(Sprite s) {
        s.add("M 16.6 1.2 C 17.4 5.8 23.4 8.6 24.6 13.4 C 25.6 12.4 25.8 10.8 25.6 9.4 C 28.8 13 29.6 17.6 28 21.8 C 26 27.4 21.4 30.4 15.8 30.4 C 9 30.4 3.6 26.2 3.2 19.8 C 3 16.4 4.4 13.4 6.2 11.4 C 6.2 13.4 6.8 14.8 8 15.6 C 7.8 10 12.6 6.6 16.6 1.2 Z", Palette.EMBER, flat(0.26));
        s.each((x, y, v) -> v + (y > 24 ? -0.06f : 0) + (x + y < 26 ? 0.1f : 0));
        s.glow(Sprite.path("M 16.4 6.4 C 17.4 10.2 21.8 12 22.8 16.4 C 23.8 16 24.6 15 25 13.8 C 26.6 17 26.4 20.6 25 23.2 C 23 27.2 19.6 28.8 15.8 28.8 C 10.8 28.8 6.2 26 5.8 20.6 C 5.6 18.6 6 17 6.8 15.6 C 7.6 17.2 9 18 10.2 17.8 C 9.4 12.8 13.4 10.4 16.4 6.4 Z"), Palette.EMBER, 15.6, 22, 13, 0.62, 0.36);
        s.glow(Sprite.path("M 15.8 12 C 16.8 15.4 20.6 16.8 21 20.6 C 21.8 20.4 22.4 19.8 22.8 19 C 23.4 24.6 19.8 28 15.8 28 C 11.4 28 8.6 25.4 8.6 21.4 C 9.6 22 11 21.8 11.8 21 C 11 17.4 13.8 15.2 15.8 12 Z"), Palette.EMBER, 15.6, 24, 11, 0.88, 0.62);
        s.glow(Sprite.path("M 15.6 18.4 C 16.6 20.6 19.2 21.4 19 24.4 C 18.8 26.6 17.4 27.6 15.6 27.6 C 13.6 27.6 12.2 26.4 12.2 24.4 C 12.2 22 14.6 21 15.6 18.4 Z"), Palette.EMBER, 15.6, 25, 6, 1, 0.92);
        s.sparkle("15,24 15,25 16,25");
        for (String spark : new String[]{"8,7", "24,4", "5,5"}) s.vein(spark + " " + spark, Palette.EMBER, 0.7);
        s.vein("9,6 9,6", Palette.EMBER, 0.45).vein("25,5 25,5", Palette.EMBER, 0.4);
    }

    private static void frozenCore(Sprite s) {
        // Six sides around a bright heart, each with its own light
        double[][] outer = new double[6][], inner = new double[6][];
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(-90 + 60 * i);
            outer[i] = new double[]{16 + 14.6 * Math.cos(angle), 16 + 14.8 * Math.sin(angle)};
            inner[i] = new double[]{16 + 7.8 * Math.cos(angle), 16 + 7.8 * Math.sin(angle)};
        }
        double[] tones = {0.62, 0.4, 0.22, 0.32, 0.58, 0.86};
        for (int i = 0; i < 6; i++) {
            double[] a = outer[i], b = outer[(i + 1) % 6], c = inner[(i + 1) % 6], d = inner[i];
            s.add("M " + a[0] + " " + a[1] + " L " + b[0] + " " + b[1] + " " + c[0] + " " + c[1] + " " + d[0] + " " + d[1] + " Z", Palette.ICE, bevel(1.2).tone(tones[i]).shadow(0)).grain(0.12, 20 + i);
        }
        StringBuilder middle = new StringBuilder("M");
        for (double[] p : inner) middle.append(' ').append(p[0]).append(' ').append(p[1]);
        s.glow(Sprite.path(middle + " Z"), Palette.CYAN, 16, 16, 8.4, 1, 0.42);
        // A snowflake frozen in the middle
        s.vein("15,10 15,21", Palette.CYAN, 1).vein("16,10 16,21", Palette.CYAN, 0.9);
        s.vein("11,13 20,18", Palette.CYAN, 0.9).vein("20,13 11,18", Palette.CYAN, 0.9);
        s.vein("13,11 15,13", Palette.CYAN, 0.8).vein("18,11 16,13", Palette.CYAN, 0.8).vein("13,20 15,18", Palette.CYAN, 0.8).vein("18,20 16,18", Palette.CYAN, 0.8);
        s.sparkle("15,15 16,15 15,16 16,16 8,8 9,8 8,9 22,22");
        s.line("5,10 5,20", 0.14);
    }

    private static void crystal(Sprite s, String lit, String dark) {
        s.add(lit, Palette.ICE, bevel(0.8).tone(0.74));
        s.add(dark, Palette.ICE, bevel(0.8).tone(0.3).shadow(0));
    }

    private static void frostShard(Sprite s) {
        // Two small crystals behind, then the long one with its lit and its dark side
        crystal(s, "M 3 9 L 7.4 13.4 L 12 21 L 8 22 Z", "M 3 9 L 4.2 15.4 L 8 22 L 9.4 19.4 Z");
        crystal(s, "M 28.4 23 L 21 21.6 L 13 23.6 L 15 27 Z", "M 28.4 23 L 22.6 27 L 15 29 L 16.6 25.4 Z");
        s.add("M 31 1 L 22.8 5 L 9.4 17.6 L 3.6 24.8 L 1 31 L 18 15 Z", Palette.ICE, bevel(0.8).tone(0.8).shadow(0.24)).fade(-1, 1, 0.2);
        s.add("M 31 1 L 27 9.2 L 14.4 22.6 L 7.2 28.4 L 1 31 L 18 15 Z", Palette.ICE, bevel(0.8).tone(0.34).shadow(0)).fade(-1, 1, 0.24);
        s.line("30,1 2,29", 0.34);
        // Facets
        s.line("22,6 23,8", 0.2).line("23,8 25,10", 0.3).line("11,17 13,18", 0.2).line("13,18 15,21", 0.3);
        s.line("16,16 22,10", -0.16).line("7,23 11,19", -0.12);
        s.sparkle("27,3 26,4 17,12 8,21");
    }

    private static void frostLantern(Sprite s) {
        s.add(Sprite.without(Sprite.oval(16, 5, 5.4, 4.4), Sprite.oval(16, 5.2, 3.2, 2.4)), Palette.DARK, round(1.2).tone(0.6).shine(0.3));
        s.add(s.both("M 16 6 L 13 6.6 L 11.6 9 L 6.4 11.6 L 6 14 L 16 14 Z"), Palette.DARK, bevel(2).tone(0.52).shine(0.4));
        s.groove("11,10 20,10", 0.22);
        // Glass with a frozen flame
        s.add("M 7.4 13 L 24.6 13 L 24.6 26.6 L 7.4 26.6 Z", Palette.ICE, flat(0.16));
        s.glow(Sprite.path("M 8.4 14 L 23.6 14 L 23.6 26 L 8.4 26 Z"), Palette.CYAN, 16, 20.6, 10, 0.72, 0.12);
        s.glow(Sprite.path("M 16 14.6 C 17 17.4 19.8 18.8 19.8 21.8 C 19.8 24.2 18.2 25.8 16 25.8 C 13.8 25.8 12.2 24.2 12.2 21.8 C 12.2 18.8 15 17.4 16 14.6 Z"), Palette.CYAN, 16, 22, 6, 1, 0.74);
        s.sparkle("15,21 16,21 15,22 16,22 15,23 16,23");
        s.vein("10,16 10,19", Palette.CYAN, 0.8).vein("11,16 11,16", Palette.CYAN, 0.8);
        // Bars in front of it
        s.add(s.both("M 6 12.6 L 8.6 12.6 L 8.6 27 L 6 27 Z"), Palette.DARK, bevel(1).tone(0.6).shine(0.3));
        s.add(s.both("M 11.4 13 L 12.6 13 L 12.6 27 L 11.4 27 Z"), Palette.DARK, flat(0.4));
        s.add(s.both("M 5 25.6 L 16 25.6 L 16 30.6 L 6.6 30.6 Z"), Palette.DARK, bevel(1.6).tone(0.52).shine(0.35));
        s.groove("8,28 23,28", 0.2);
        s.rivets("6,26 24,26", Palette.TITANIUM);
        s.ink("6,12 25,12", Palette.DARK, 0.78);
        // Ice on the roof
        s.ink("8,12 8,14", Palette.ICE, 0.8).ink("9,12 9,13", Palette.ICE, 0.9).ink("21,12 21,13", Palette.ICE, 0.85).ink("22,12 22,15", Palette.ICE, 0.7).ink("10,11 12,10", Palette.ICE, 0.95);
    }

    // ---- Blood Reaver ----

    private static void bloodstone(Sprite s) {
        String[] shapes = {
                "M 8 4 L 16 3 L 13 9.6 L 9.4 11.4 Z", "M 24 4 L 16 3 L 19 9.6 L 22.6 11.4 Z", "M 16 3 L 13 9.6 L 19 9.6 Z",      // crown
                "M 8 4 L 1.2 12 L 9.4 11.4 Z", "M 24 4 L 30.8 12 L 22.6 11.4 Z",
                "M 13 9.6 L 19 9.6 L 22.6 11.4 L 21 14 L 11 14 L 9.4 11.4 Z",                                                   // table
                "M 1.2 12 L 9.4 11.4 L 16 30.8 Z", "M 9.4 11.4 L 11 14 L 16 30.8 Z", "M 30.8 12 L 22.6 11.4 L 16 30.8 Z", "M 22.6 11.4 L 21 14 L 16 30.8 Z",
                "M 11 14 L 16 14 L 16 30.8 Z", "M 21 14 L 16 14 L 16 30.8 Z"};
        double[] tones = {0.8, 0.46, 0.66, 0.6, 0.28, 0.92, 0.4, 0.56, 0.1, 0.24, 0.74, 0.44};
        s.add("M 8 4 L 16 3 L 24 4 L 30.8 12 L 16 30.8 L 1.2 12 Z", Palette.BLOOD, flat(0.4)).fade(1, 0, 0.5);
        for (int i = 0; i < shapes.length; i++) s.add(shapes[i], Palette.BLOOD, flat(tones[i]).shadow(0)).fade(0, 1, i > 5 ? 0.18 : 0);
        s.line("3,11 8,5", 0.3).line("9,4 15,3", 0.2).line("9,12 15,28", 0.2).line("22,12 17,28", 0.24).line("13,9 9,11", 0.2);
        s.glow(Sprite.path("M 14 16.4 L 18 16.4 L 16 23 Z"), Palette.RED, 15, 17, 6, 0.8, 0.5);
        s.sparkle("10,6 11,6 10,7 13,11 14,11 15,11 26,11");
    }

    private static void bloodShard(Sprite s) {
        s.add("M 2.4 16.6 L 8 18.6 L 14 27.4 L 13 30.4 L 7.4 27.6 Z", Palette.BLOOD, bevel(1.2).tone(0.64)).line("4,18 12,28", 0.24);
        s.add("M 2.4 16.6 L 7.4 27.6 L 13 30.4 Z", Palette.BLOOD, flat(0.24).shadow(0)).line("5,22 10,28", 0.16);
        s.add("M 24.4 13 L 30 18.4 L 28 22.6 L 22.4 18.4 Z", Palette.BLOOD, bevel(1).tone(0.4)).line("25,15 28,19", 0.3);
        s.add("M 9 1.2 L 16.4 5.6 L 25 19.6 L 26.4 28 L 25 30.6 L 17.4 20.4 Z", Palette.BLOOD, bevel(1.2).tone(0.68).shadow(0.22)).grain(0.12, 4);
        s.add("M 9 1.2 L 10.4 8.6 L 16.6 21.4 L 25 30.6 L 17.4 19 Z", Palette.BLOOD, bevel(1).tone(0.3).shadow(0)).grain(0.12, 9);
        s.vein("13,8 16,14", Palette.RED, 0.8).vein("17,15 21,23", Palette.RED, 0.66).vein("18,16 21,22", Palette.RED, 0.86);
        s.groove("19,11 16,13", 0.24).groove("23,18 20,20", 0.22);
        s.sparkle("12,4 13,5 19,12");
    }

    private static void whetstone(Sprite s) {
        // Top and side of a worn block of stone
        s.add("M 22.6 1.6 L 29.8 6.6 L 30.6 10.4 L 14 27.2 L 11 24.4 Z", Palette.STONE, bevel(1).tone(0.26)).grain(0.16, 8);
        s.add("M 22.6 1.6 L 29.8 6.6 L 13.4 24 L 5 17.6 Z", Palette.STONE, bevel(1.4).tone(0.66).shadow(0).shine(0.2)).grain(0.2, 3);
        s.groove("20,5 25,9", 0.16).groove("16,9 20,13", 0.14);
        s.add("M 24.2 6 L 26 7.4 L 11 22.6 L 9 21 Z", Palette.DARK, flat(0.04));
        s.vein("24,7 11,20", Palette.RED, 0.66).vein("25,7 11,21", Palette.RED, 0.5).vein("21,10 14,17", Palette.RED, 0.9);
        s.line("9,15 13,18", -0.16).line("26,14 28,12", 0.2).line("18,22 21,19", 0.16);
        // The grip
        s.add("M 7.4 13.8 L 15.6 20.2 L 15.6 25 L 8.4 30.6 L 1.4 25.4 L 1.4 20 Z", Palette.BLOOD, round(3).tone(0.46).shine(0.25));
        s.groove("6,15 14,22", 0.3).groove("4,17 12,24", 0.3).groove("2,20 10,27", 0.3);
        s.add("M 8.2 12.4 L 17.2 19.6 L 15.2 22 L 6.2 14.8 Z", Palette.GOLD, bevel(1).tone(0.55).shine(0.4));
        s.add(Sprite.circle(4, 27.4, 2.6), Palette.GOLD, round(2.4).tone(0.5).shine(0.4));
        s.sparkle("22,4");
    }

    // ---- Beastmaster ----

    private static void beastHeart(Sprite s) {
        // Arteries, cut open
        s.add(Sprite.band(Sprite.path("M 12 11 C 8.6 7 10 3.4 14.6 3.2 C 19 3.2 19.6 7 18.4 11"), 4.6), Palette.FLESH, round(2.3).tone(0.44).shine(0.2));
        s.add(Sprite.band(Sprite.path("M 22 10 C 21.4 6.8 23 4.8 26 4"), 4.4), Palette.BLOOD, round(2.2).tone(0.42).shine(0.2));
        s.add(Sprite.turned(Sprite.oval(27, 3.8, 1.2, 2), -14, 27, 3.8), Palette.BLOOD, flat(0));
        s.add(Sprite.band(Sprite.path("M 7.4 10 C 7 7.6 6 6 4.4 4.8"), 3.4), Palette.BLOOD, round(1.7).tone(0.42));
        s.add(Sprite.turned(Sprite.oval(4, 4.4, 1.5, 1), -40, 4, 4.4), Palette.BLOOD, flat(0));
        s.add("M 15.6 10 C 11.8 6.6 5.4 7.6 3 12.2 C 0.8 17 3.8 23 9.6 27 C 12.8 29 15.6 30.4 18 30.8 C 20.6 28.6 24.4 26.2 27 22.6 C 30.6 17.2 30 11 25.4 8.8 C 22 7.4 18 8 15.6 10 Z", Palette.FLESH, round(6.6).tone(0.52).shine(0.35)).grain(0.1, 14);
        s.groove("16,10 16,12", 0.2).groove("6,21 10,24 13,28", 0.18).groove("25,21 22,24", 0.18).line("5,14 4,18", -0.16);
        // Three claw marks that glow from inside
        for (int i = 0; i < 3; i++) {
            double x = 7.4 + 5.6 * i, y = 12.4 + (i == 1 ? -0.6 : 0.6);
            s.add("M " + (x + 4.6) + " " + y + " C " + (x + 4.4) + " " + (y + 4.6) + " " + (x + 2.8) + " " + (y + 9) + " " + x + " " + (y + 12.4)
                    + " C " + (x + 0.6) + " " + (y + 7) + " " + (x + 1.8) + " " + (y + 3) + " " + (x + 4.6) + " " + y + " Z", Palette.FLESH, flat(0));
            s.glow(Sprite.path("M " + (x + 4.2) + " " + (y + 1.6) + " C " + (x + 3.9) + " " + (y + 4.8) + " " + (x + 2.6) + " " + (y + 8.4) + " " + (x + 0.7) + " " + (y + 11)
                    + " C " + (x + 1) + " " + (y + 7) + " " + (x + 2.2) + " " + (y + 3.6) + " " + (x + 4.2) + " " + (y + 1.6) + " Z"), Palette.EMBER, x + 2.4, y + 6, 6, 0.92, 0.46);
        }
        s.sparkle("7,11 6,12");
    }

    private static void thickHide(Sprite s) {
        Shape pelt = s.both("M 16 2.6 C 14.6 2.6 13.4 1.2 12 1.6 C 10.8 3.4 11 5 9.6 6 C 8 6.4 6 3 3.4 1.8 L 1.2 3.4 C 2 6.4 5 8.4 6 11.4 C 6.6 14 6.2 17.6 5.6 20 C 4.6 23 2 24.6 1.2 27.6 L 2.6 30 C 5.4 29.4 7.6 26.6 9.8 26.2 C 12 26.2 13 28.2 14.4 28.6 L 16 30.8 Z");
        s.add(pelt, Palette.FUR, bevel(1.6).tone(0.5)).streaks(0.15, 1, 0.42, 7);
        Shape inside = s.both("M 16 5 C 14 5.4 12.4 7.6 10.2 8.4 C 9 9.6 9 15 8.6 19.4 C 8.4 21.6 9.8 23.4 12 23.6 C 13.8 23.8 15 25.4 16 26.6 Z");
        s.add(inside, Palette.LEATHER, round(3).tone(0.56).depth(0.6)).grain(0.26, 21);
        s.each((x, y, v) -> v - (Math.abs(x - 15.5f) < 1 ? 0.18f : 0));
        // Stitches around the edge, and folds
        for (int y = 9; y < 23; y += 3) s.ink("9," + y + " 9," + (y + 1), Palette.BONE, 0.7).ink("22," + y + " 22," + (y + 1), Palette.BONE, 0.55);
        s.groove("12,10 13,14", 0.14).groove("19,17 18,21", 0.14).groove("12,19 14,21", 0.12);
    }

    private static void huntersCharm(Sprite s) {
        s.add(Sprite.without(Sprite.path("M 16 0.8 C 22 0.8 24.4 4.2 23.4 8 L 20.6 14 L 11.4 14 L 8.6 8 C 7.6 4.2 10 0.8 16 0.8 Z"), Sprite.path("M 16 3.2 C 20.4 3.2 21.8 5.2 21 7.8 L 18.4 13 L 13.6 13 L 11 7.8 C 10.2 5.2 11.6 3.2 16 3.2 Z")), Palette.LEATHER, round(1.2).tone(0.45));
        for (String knot : new String[]{"9,5", "22,5", "12,2", "19,2"}) s.ink(knot + " " + knot, Palette.LEATHER, 0.85);
        // Teeth hang below
        s.add(s.both("M 5.6 22 L 10 22 C 10 26 8.8 29 6.4 31 C 6.2 28 4.6 25.6 5.6 22 Z"), Palette.BONE, round(2.2).tone(0.6).shine(0.2));
        s.add("M 13.4 22 L 18.6 22 C 18.6 26 17.6 29.4 16 31.4 C 14.4 29.4 13.4 26 13.4 22 Z", Palette.BONE, round(2.4).tone(0.64).shine(0.2));
        s.add("M 7 10.6 L 25 10.6 L 28.6 14.4 L 28.6 20.6 L 25 24.4 L 7 24.4 L 3.4 20.6 L 3.4 14.4 Z", Palette.GOLD, bevel(2.2).tone(0.55).shine(0.4));
        s.groove("8,13 23,13", 0.22).groove("8,21 23,21", 0.22);
        s.rivets("5,16 25,16", Palette.GOLD);
        // The stone: a beast's eye
        s.add(Sprite.oval(16, 17.4, 7, 4.8), Palette.LEATHER, flat(0.02));
        s.glow(Sprite.oval(16, 17.4, 5.8, 3.8), Palette.GREEN, 15, 16.6, 6, 0.95, 0.32);
        s.add(Sprite.oval(16, 17.4, 1.1, 3.4), Palette.MOSS, flat(0));
        s.sparkle("13,15 12,16");
    }

    private static void beastWhistle(Sprite s) {
        // The cord it hangs on
        s.add(Sprite.band(Sprite.path("M 9.6 3.4 C 18 0.4 26.6 5 26.4 19"), 1.6), Palette.LEATHER, round(0.8).tone(0.5));
        s.add("M 24.6 9.4 L 28.4 9 L 28.6 12 L 25 12.6 Z", Palette.GREEN, bevel(1).tone(0.5).shine(0.3));
        // The horn: thick at the top left, thin where it's blown
        s.add("M 2 5.4 C 3 1.8 8 0.4 11 3 C 12.4 9.6 15.6 14.6 23.4 19.4 L 21 26 C 11.4 23.2 3.4 14.8 2 5.4 Z", Palette.BONE, round(4.6).tone(0.54).shine(0.3)).streaks(0.6, 1, 0.12, 5);
        s.add(Sprite.turned(Sprite.oval(6.4, 4.2, 3.7, 1.9), -16, 6.4, 4.2), Palette.FUR, flat(0.04));
        s.add(Sprite.turned(Sprite.oval(6.6, 4.7, 2.6, 0.9), -16, 6.6, 4.7), Palette.FUR, flat(0.34));
        // Gold rim, and signs that glow
        s.add("M 1.8 7 L 5 8.6 L 11.6 6 L 12.6 9.4 L 6.4 12.4 L 3 11 Z", Palette.GOLD, bevel(1.1).tone(0.55).shine(0.4));
        s.vein("9,14 9,16", Palette.GREEN, 0.55).vein("8,15 10,15", Palette.GREEN, 0.85).vein("13,17 13,20", Palette.GREEN, 0.6).vein("12,18 14,19", Palette.GREEN, 0.9);
        // Leather grip and golden mouthpiece
        s.add("M 17 14.8 L 22.6 18.6 L 20.4 26.4 L 14.4 23.6 Z", Palette.LEATHER, round(2.8).tone(0.48));
        s.groove("18,17 16,24", 0.26).groove("20,19 18,25", 0.26);
        s.add("M 22 17.4 L 25.4 19.6 L 29.6 20.4 L 30.8 23 L 29.4 26.2 L 24.4 27 L 20 26.6 Z", Palette.GOLD, round(3).tone(0.52).shine(0.4));
        s.groove("24,20 23,26", 0.22);
        s.add(Sprite.oval(29.2, 23.3, 1.1, 1.9), Palette.GOLD, flat(0.02));
    }

    // ---- The faces in the summoning menu ----

    private static void titan(Sprite s) {
        // Horns, then the helmet with its crest, visor and jaw
        s.add(s.both("M 6.4 17 L 1 13 L 0.8 3 C 1.4 1.4 2.8 1 3.8 2 L 4.6 9.4 L 8.6 11.6 Z"), Palette.BONE, round(2.4).tone(0.56).shine(0.2)).streaks(0.1, 1, 0.12, 3);
        s.add(s.both("M 3.6 12.6 L 9 10.6 L 9 17.6 L 5 18 Z"), Palette.DARK, bevel(1.4).tone(0.5).shine(0.3));
        s.add(s.both("M 16 2.4 C 9.6 2.4 6 6.4 5.6 13 L 5.6 24.6 L 9.4 30.6 L 16 30.6 Z"), Palette.TITANIUM, round(5).tone(0.52).shine(0.4)).streaks(0.2, 1, 0.1, 6);
        s.groove("9,7 8,12", 0.2).groove("22,7 23,12", 0.2);
        s.add(s.both("M 16 12.2 L 6.6 11.4 L 6.6 15.4 L 9.4 19.2 L 12.4 19.6 L 12.4 26.6 L 16 27.8 Z"), Palette.DARK, bevel(1).tone(0.12));
        s.glow(s.both("M 16 14.2 L 8 13.6 L 8 15.4 L 9.8 17.6 L 14 18 L 14.4 25 L 16 25.6 Z"), Palette.CYAN, 16, 15.6, 10, 0.95, 0.4);
        s.sparkle("9,14 10,14 21,14 22,14 15,15 16,15");
        s.add(s.both("M 6 22.4 L 12.2 24.6 L 13.4 28 L 16 28.6 L 16 31 L 9 31 L 5.6 26.4 Z"), Palette.TITANIUM, bevel(1.4).tone(0.48).shine(0.2));
        s.groove("8,27 11,29", 0.22).groove("23,27 20,29", 0.22);
        s.add(s.both("M 5 19.4 L 9 21 L 12.6 21.6 L 12.6 23.8 L 5.4 22.6 Z"), Palette.GOLD, bevel(1).tone(0.5).shine(0.3));
        s.add("M 14 1 L 18 1 L 18.6 11.4 L 16 14.6 L 13.4 11.4 Z", Palette.GOLD, bevel(1.6).tone(0.56).shine(0.4));
        s.rivets("6,16 24,16", Palette.TITANIUM);
    }

    private static void frostWarden(Sprite s) {
        // Crown of ice
        s.add(s.both("M 2 12.4 L 1.6 3 L 6.6 9 Z"), Palette.ICE, bevel(1.4).tone(0.56).shine(0.3));
        s.add(s.both("M 6.6 10 L 7.4 1.2 L 13 9 Z"), Palette.ICE, bevel(1.6).tone(0.6).shine(0.3));
        s.add("M 12 10 L 16 0.6 L 20 10 Z", Palette.ICE, bevel(1.8).tone(0.64).shine(0.4));
        // Hood
        s.add(s.both("M 16 8 L 4.4 9.4 L 1.8 17 L 2.6 26 L 6.6 31 L 16 31 Z"), Palette.CLOTH, round(4).tone(0.5)).streaks(0.2, 1, 0.16, 8);
        s.add(s.both("M 16 11 L 7.4 12 L 5 18 L 6 26 L 10 31 L 16 31 Z"), Palette.CLOTH, flat(0));
        // Skull with an angry brow
        s.add(s.both("M 16 11 C 10.4 11 6.6 13.6 6.6 18.6 C 6.6 21 7.4 22.4 8.6 23.4 L 9.2 25.6 L 11.2 26.4 L 11.6 30 L 16 31 Z"), Palette.BONE, round(4).tone(0.54).shine(0.2)).grain(0.1, 6);
        s.add(s.both("M 14.8 20.2 L 8.4 16.2 L 7.8 19.6 L 9.4 23 L 12.8 23.6 L 14.8 22.2 Z"), Palette.CLOTH, flat(0));
        for (int side = 0; side < 2; side++) {
            Shape eye = Sprite.path("M 13.6 20.6 L 9.4 18 L 9.2 19.8 L 10.6 21.8 L 12.6 22.2 Z");
            s.glow(side == 0 ? eye : s.flipped(eye), Palette.CYAN, side == 0 ? 11.4 : 20.6, 20.4, 3, 0.95, 0.42);
        }
        s.ink("9,16 14,19", Palette.BONE, 0.86).ink("22,16 17,19", Palette.BONE, 0.7);
        s.add("M 16 22 L 17.8 25 L 16 24.4 L 14.2 25 Z", Palette.CLOTH, flat(0));
        s.groove("10,24 11,25", 0.24).groove("21,24 20,25", 0.24);
        s.ink("11,27 20,27", Palette.BONE, 0.12);
        for (int x = 12; x <= 19; x += 2) s.ink(x + ",26 " + x + ",29", Palette.BONE, 0.1);
        // Band of the crown
        s.add(s.both("M 16 8.4 L 3.4 10 L 3 13.6 L 16 12.4 Z"), Palette.ICE, bevel(1.2).tone(0.46).shine(0.3));
        s.add("M 16 7.4 L 19 10.8 L 16 15 L 13 10.8 Z", Palette.DARK, bevel(1).tone(0.6));
        s.glow(Sprite.path("M 16 9 L 17.6 10.9 L 16 13.2 L 14.4 10.9 Z"), Palette.CYAN, 15.6, 10.6, 2.6, 1, 0.6);
        s.line("16,2 16,7", 0.2).line("8,4 9,8", 0.2);
        s.groove("4,18 5,27", 0.16).groove("27,18 26,27", 0.16);
        s.ink("4,14 4,16", Palette.ICE, 0.8).ink("6,14 6,15", Palette.ICE, 0.75).ink("25,14 25,17", Palette.ICE, 0.7).ink("28,14 28,15", Palette.ICE, 0.7);
    }

    private static void bloodReaver(Sprite s) {
        // Ears, head, and the side without skin
        s.add(s.both("M 7 11 L 1.8 9.4 L 0.8 13 L 2.6 20 L 7 20 Z"), Palette.PIG, bevel(1.8).tone(0.46));
        s.add(s.both("M 6 13 L 3 12 L 3.6 17.6 L 6 18 Z"), Palette.PIG, flat(0.12));
        Shape head = Sprite.path("M 16 5 C 9.4 5 6 7.6 5.6 13 L 5.2 24 L 8 29.6 L 11 31 L 21 31 L 24 29.6 L 26.8 24 L 26.4 13 C 26 7.6 22.6 5 16 5 Z");
        s.add(head, Palette.PIG, round(4.4).tone(0.54).shine(0.12)).grain(0.12, 3);
        s.add(Sprite.within(head, Sprite.path("M 14.8 3 L 13.6 9 L 15 12 L 12.8 15.6 L 13.8 18.6 L 10 21 L 9.4 25 L 4 26 L 4 3 Z")), Palette.BONE, round(4).tone(0.56).shine(0.15)).grain(0.14, 9);
        s.ink("14,6 13,9 14,12 12,15 13,18 10,20 9,24", Palette.BLOOD, 0.2);
        s.groove("8,8 10,11", 0.22).groove("22,9 24,12", 0.12);
        // Eyes
        s.add("M 7.4 14.6 L 12.6 15 L 12.2 19 L 8.4 19.4 L 7 17.4 Z", Palette.PIG, flat(0));
        s.add("M 24.8 14 L 18.6 16.4 L 19.4 19 L 23.6 19.2 L 25.2 17.4 Z", Palette.PIG, flat(0));
        s.glow(Sprite.oval(10.4, 17.2, 1.7, 1.4), Palette.RED, 10.2, 17, 2, 0.95, 0.5);
        s.glow(Sprite.oval(21.8, 17.4, 1.9, 1.2), Palette.RED, 21.6, 17.2, 2, 0.95, 0.5);
        s.ink("18,14 24,12", Palette.PIG, 0.12).ink("18,15 21,14", Palette.PIG, 0.12);
        // Snout, mouth and tusks
        s.add("M 8 27.4 L 24 27.4 L 22.6 30.8 L 9.4 30.8 Z", Palette.PIG, flat(0.06));
        s.add(s.both("M 16 20 L 9.6 20.6 L 8.4 23.6 L 9.4 27.4 L 16 28 Z"), Palette.PIG, round(2.6).tone(0.62).shine(0.2));
        s.add(s.both("M 11.2 22.6 L 14.2 22.6 L 13.8 26 L 11.6 25.6 Z"), Palette.PIG, flat(0));
        s.add(s.both("M 5 29.4 C 3.8 26 4.4 22.4 6 19.8 C 6.6 22.6 7.6 24.6 9.2 26.4 L 9 30 Z"), Palette.BONE, round(2.2).tone(0.64).shine(0.3));
        for (int x = 11; x <= 20; x += 3) s.ink(x + ",28 " + x + ",29", Palette.BONE, 0.7);
        // Mohawk
        s.add("M 12.4 9.6 L 11 4.4 L 13 4.8 L 12.8 1 L 15.4 3 L 17 0.6 L 18.4 3.2 L 20.8 1.8 L 20.4 5.2 L 22 5.6 L 19.6 9.8 L 16 12.4 Z", Palette.BLOOD, round(3).tone(0.55).shine(0.2)).streaks(0.1, 1, 0.34, 4);
    }

    private static void beastmaster(Sprite s) {
        // Fur cloak around the face
        s.add(s.both("M 16 10 L 4 12 L 2.4 20 L 1.4 31 L 16 31 Z"), Palette.FUR, bevel(2).tone(0.42)).streaks(0.2, 1, 0.42, 5);
        s.add(s.both("M 16 14 L 8 15 L 7 26 L 16 31 Z"), Palette.FUR, flat(0));
        // Eyes in the dark, nose and beard
        s.add(s.both("M 16 17.6 L 9 17.6 L 9 23.6 L 16 25 Z"), Palette.LEATHER, flat(0.24));
        s.add(s.both("M 13.6 19 L 9.4 18.4 L 9.6 21 L 13.4 21.6 Z"), Palette.FUR, flat(0));
        s.glow(s.both("M 13.2 19.4 L 10 19 L 10.2 20.8 L 13 21.2 Z"), Palette.GREEN, 11.6, 20, 2.4, 0.98, 0.6);
        s.glow(s.flipped(Sprite.path("M 13.2 19.4 L 10 19 L 10.2 20.8 L 13 21.2 Z")), Palette.GREEN, 20.4, 20, 2.4, 0.98, 0.6);
        s.add("M 14.8 19.4 L 17.2 19.4 L 17.8 23.4 L 14.2 23.4 Z", Palette.LEATHER, bevel(1).tone(0.55));
        s.add(s.both("M 16 23 L 12.4 22.8 L 8 21.8 L 7.6 26 L 10 29 L 12.4 31 L 16 31.4 Z"), Palette.GREY, round(3).tone(0.52)).streaks(0.1, 1, 0.42, 3);
        s.ink("14,25 17,25", Palette.GREY, 0);
        // The skull he wears, with its horns
        s.add(s.both("M 7 11.6 L 2.6 9 C 0.6 6.6 0.6 3 1.8 0.8 C 3.2 1.4 4 3.6 5.4 5 L 9.6 7.2 Z"), Palette.BONE, round(2.2).tone(0.52).shine(0.2)).streaks(1, 1, 0.16, 5);
        s.add(s.both("M 16 3 C 10.6 3 6.8 5.4 6 9.6 L 7.6 14.4 L 11 15.4 L 12 18.4 L 16 19 Z"), Palette.BONE, round(4).tone(0.58).shine(0.2)).grain(0.14, 8);
        s.add(s.both("M 13.6 9.6 L 8.6 8.6 L 8.8 12.4 L 11.6 13.6 L 14 12.4 Z"), Palette.FUR, flat(0));
        s.add(s.both("M 15.4 14 L 14 15.8 L 15.4 16.4 Z"), Palette.FUR, flat(0.06));
        for (int x = 12; x <= 19; x += 2) s.ink(x + ",17 " + x + ",18", Palette.BONE, 0.3);
        s.groove("15,4 15,8 16,10", 0.2).groove("10,6 12,7", 0.14);
        s.sparkle("10,6");
    }
}
