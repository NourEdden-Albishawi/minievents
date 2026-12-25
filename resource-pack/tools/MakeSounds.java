import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Makes the sounds of the bosses for the resource pack. Run from the resource-pack folder:
 *   java --enable-native-access=ALL-UNNAMED -cp <jorbis-*.jar, comes with Minecraft> tools/MakeSounds.java <folder with avcodec-*.dll> [bosses or names]
 *
 * sounds/recipes.txt says what each one is mixed of: free recordings from sounds/free, and sounds made from nothing.
 * To listen to all of them, open previews/sounds.html. "lists" instead of a boss only writes that page and the lists again.
 */
public class MakeSounds {

    static final Path PACK = Path.of("pack", "assets", "jfg"), FREE = Path.of("sounds", "free"), RECIPES = Path.of("sounds", "recipes.txt");
    static final Map<String, String> NAMES = Map.of("titan", "Titan", "frost_warden", "Frost Warden", "blood_reaver", "Blood Reaver", "beastmaster", "Beastmaster");
    /** How far they can be heard, in blocks. BossSounds in the plugin has the same number. */
    static final int REACH = 48;

    /** One part of a sound: a recording or something made up, and what's done to it. */
    record Layer(List<String> from, Map<String, String> how, double decibels) { }

    /** @param kept files that already exist and stay as they are, instead of layers */
    record Recipe(String boss, String name, int takes, Map<String, String> how, String caption, List<Layer> layers, List<String> kept) {
        String id() { return boss + "." + name; }
        List<String> files() {
            if (!kept.isEmpty()) return kept;
            String file = name.replace('-', '_');
            return takes == 1 ? List.of(file) : IntStream.rangeClosed(1, takes).mapToObj(take -> file + "_" + take).toList();
        }
    }

    // ---- Recipes ----

    static List<Recipe> recipes() throws Exception {
        List<Recipe> recipes = new ArrayList<>();
        int number = 0;
        for (String row : Files.readAllLines(RECIPES)) {
            number++;
            if (row.isBlank() || row.startsWith("#")) continue;
            try {
                if (row.startsWith(" ")) recipes.getLast().layers.add(layer(row.strip().split("\\s+")));
                else recipes.add(recipe(row));
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("Line " + number + " of " + RECIPES + ": " + row, ex);
            }
        }
        return recipes;
    }

    private static Recipe recipe(String row) {
        String[] part = row.split("\\s*\\|\\s*", 2), words = part[0].split("\\s+");
        Map<String, String> how = new LinkedHashMap<>();
        int takes = 1;
        for (int i = 2; i < words.length; i++) {
            if (words[i].matches("x\\d")) takes = words[i].charAt(1) - '0';
            else option(how, words[i]);
        }
        return new Recipe(words[0], words[1], takes, how, part[1], new ArrayList<>(), how.containsKey("keep") ? List.of(how.get("keep").split(",")) : List.of());
    }

    private static Layer layer(String[] words) {
        Map<String, String> how = new LinkedHashMap<>();
        double decibels = 0;
        for (int i = 1; i < words.length; i++) {
            if (words[i].matches("[+-][\\d.]+")) decibels = Double.parseDouble(words[i]);
            else option(how, words[i]);
        }
        return new Layer(List.of(words[0].split("\\|")), how, decibels);
    }

    private static void option(Map<String, String> how, String word) {
        int is = word.indexOf('=');
        how.put(is < 0 ? word : word.substring(0, is), is < 0 ? "" : word.substring(is + 1));
    }

    private static double number(Map<String, String> how, String key, double usual) {
        return how.containsKey(key) ? Double.parseDouble(how.get(key)) : usual;
    }

    /** "80:120:50" is a curve through these values, evenly spread along the sound. */
    private static Wave.Curve curve(Map<String, String> how, String key, String usual) {
        double[] values = Arrays.stream(how.getOrDefault(key, usual).split(":")).mapToDouble(Double::parseDouble).toArray();
        if (values.length == 1) return part -> values[0];
        double[] points = new double[values.length * 2];
        for (int i = 0; i < values.length; i++) {
            points[i * 2] = i / (values.length - 1.0);
            points[i * 2 + 1] = values[i];
        }
        return Wave.curve(points);
    }

    // ---- Mixing ----

    private static final Map<String, Supplier<float[]>> ROOMS = Map.of(
            "near", () -> Wave.hall(0.35, 5000, 0.008, 7),
            "open", () -> Wave.hall(0.9, 4200, 0.055, 3),
            "cave", () -> Wave.hall(2.3, 3000, 0.04, 9),
            "ice", () -> Wave.hall(1.7, 8000, 0.02, 9),
            "steel", () -> Wave.highPass(Wave.steel(0.9, 5), 250));

    /** A whole sound, finished. Every take is a little different. */
    static float[] make(Recipe recipe, int take, Recordings recordings) {
        Random random = new Random(recipe.id().hashCode() * 31L + take);
        float[] all = new float[0];
        for (Layer layer : recipe.layers) {
            int seed = random.nextInt(1 << 20);
            double other = take == 0 ? 0 : random.nextDouble(-1, 1);
            String only = layer.how.get("only");
            if (only != null && only.indexOf('1' + take) < 0) continue;
            float[] one = one(layer, take, other, seed, recordings);
            double loud = Math.pow(10, (-14 + layer.decibels) / 20) / strength(one);
            int times = (int) number(layer.how, "times", 1);
            double at = number(layer.how, "at", 0), every = number(layer.how, "every", 0.1), softer = number(layer.how, "softer", 1);
            for (int i = 0; i < times; i++) {
                double jitter = i == 0 ? 0.03 * other * Math.min(1, at) : (random.nextDouble() - 0.5) * every * 0.16;
                all = Wave.mixed(all, one, loud * Math.pow(softer, i), Math.max(0, at + i * every + jitter));
            }
        }
        String room = recipe.how.get("room");
        if (room != null) {
            String[] part = room.split(":");
            all = Wave.echoed(all, ROOMS.get(part[0]).get(), Double.parseDouble(part[1]));
        }
        all = Wave.highPass(all, 32);
        for (int round = 0; round < 4; round++) {
            all = Wave.limited(Wave.louder(all, Math.pow(10, (number(recipe.how, "loud", -12) - loudest(all)) / 20)), 0.8);
        }
        int end = all.length;
        while (end > 0 && Math.abs(all[end - 1]) < 0.004) end--;
        end = Math.min(end, Wave.samples(number(recipe.how, "end", 12)));
        return Wave.faded(Wave.fitted(all, end), 0.0008, Math.min(0.12, end * 0.3 / Wave.RATE));
    }

    private static float[] one(Layer layer, int take, double other, int seed, Recordings recordings) {
        Map<String, String> how = layer.how;
        String from = layer.from.get(take % layer.from.size());
        float[] all = from.contains(":") ? recordings.get(from) : made(from, how, seed);
        if (how.containsKey("from") || how.containsKey("to")) {
            all = Arrays.copyOfRange(all, Math.min(all.length - 1, Wave.samples(number(how, "from", 0))), Math.min(all.length, Wave.samples(number(how, "to", 99))));
            all = Wave.faded(all, 0.002, Math.min(0.03, all.length * 0.3 / Wave.RATE));
        }
        if (how.containsKey("sharp")) { // starts right where it gets loud
            int start = 0;
            while (start < all.length - 1 && Math.abs(all[start]) < Wave.peak(all) * 0.45) start++;
            all = Wave.faded(Arrays.copyOfRange(all, Math.max(0, start - Wave.samples(0.004)), all.length), 0.004, 0.005);
        }
        if (how.containsKey("back")) {
            float[] turned = new float[all.length];
            for (int i = 0; i < all.length; i++) turned[i] = all[all.length - 1 - i];
            all = turned;
        }
        double speed = Math.pow(2, (number(how, "up", 0) + other * number(how, "vary", 0.8)) / 12);
        Wave.Curve bend = curve(how, "bend", "1");
        if (speed != 1 || how.containsKey("bend")) all = Wave.played(all, Wave.RATE, part -> speed * bend.at(part));
        if (how.containsKey("longer")) all = Wave.stretched(all, number(how, "longer", 1));
        if (how.containsKey("growl")) all = Wave.mixed(Wave.louder(all, 0.5), Wave.growled(all, number(how, "growl", 1), seed), 0.7, 0);
        if (how.containsKey("whisper")) all = Wave.mixed(Wave.louder(all, 1 - number(how, "whisper", 1)), Wave.whispered(all, seed), 1.4 * number(how, "whisper", 1), 0);
        if (how.containsKey("drive")) all = Wave.driven(Wave.louder(all, 0.9 / (Wave.peak(all) + 1e-9)), number(how, "drive", 2));
        if (how.containsKey("tube")) all = Wave.tube(all, number(how, "tube", 5), 0.5, 0.4);
        if (how.containsKey("high")) all = Wave.highPass(all, number(how, "high", 200));
        if (how.containsKey("low")) all = Wave.lowPass(Wave.lowPass(all, number(how, "low", 2000)), number(how, "low", 2000) * 1.4);
        if (how.containsKey("treble")) all = Wave.treble(all, 3500, number(how, "treble", 0));
        if (how.containsKey("mid")) all = Wave.boost(all, 1300, 0.7, number(how, "mid", 0));
        if (how.containsKey("fade")) {
            double fade = number(how, "fade", 4);
            float[] fading = all.clone();
            for (int i = 0; i < fading.length; i++) fading[i] *= (float) Math.exp(-fade * i / Wave.RATE);
            all = fading;
        }
        if (how.containsKey("shape")) all = Wave.shaped(all, curve(how, "shape", "1"));
        return Wave.faded(all, number(how, "in", 0.0005), Math.min(number(how, "out", 0.01), all.length * 0.9 / Wave.RATE));
    }

    /** Something that nobody recorded. */
    private static float[] made(String what, Map<String, String> how, int seed) {
        double seconds = number(how, "long", 0.5);
        return switch (what) {
            case "thump" -> Synth.thump(seconds, number(how, "deep", 38), number(how, "punch", 3), seed);
            case "boom" -> Synth.boom(seconds, number(how, "deep", 32), number(how, "bright", 2500), seed);
            case "rumble" -> Synth.rumble(seconds, number(how, "tone", 120), seed);
            case "whoosh" -> Synth.whoosh(seconds, curve(how, "tone", "400:1200:500"), number(how, "narrow", 1.4), number(how, "peak", 0.55), seed);
            case "wind" -> Synth.wind(seconds, number(how, "tone", 500), seed);
            case "hum" -> Synth.hum(seconds, curve(how, "tone", "55"), seed);
            case "zap" -> Synth.zap(seconds, number(how, "each", 45), seed);
            case "chime" -> Synth.chime(seconds, number(how, "tone", 1500), (int) number(how, "count", 1), seed);
            case "riser" -> Synth.riser(seconds, curve(how, "tone", "120:600"), number(how, "air", 0.6), seed);
            case "heart" -> Synth.heart(number(how, "deep", 46), seed);
            case "drone" -> Synth.drone(seconds, curve(how, "tone", "44"), number(how, "bright", 700), seed);
            case "horn" -> Synth.horn(seconds, curve(how, "tone", "110"), seed);
            case "clang" -> Throat.clang(seconds, number(how, "deep", 0.6), seed);
            case "cracks" -> Throat.cracks(seconds, (int) number(how, "count", 14), !how.containsKey("growing"), seed);
            case "snort" -> Throat.snort(seconds, number(how, "large", 0.8), seed);
            case "breath" -> Throat.breath(seconds, how.containsKey("inward"), number(how, "large", 1), seed);
            case "chop" -> Throat.chop(seconds, curve(how, "tone", "160:112"), number(how, "large", 0.9), number(how, "rough", 1), seed);
            case "whistle" -> Throat.whistle(seconds, curve(how, "tone", "1750:2500"), curve(how, "loud", "0:1:0.8:0"), seed);
            case "cry" -> Throat.cry(seconds, curve(how, "tone", "90:120:60"), curve(how, "open", "0.3:0.9:0.3"), curve(how, "loud", "0:1:0.7:0"),
                    number(how, "large", 0.7), number(how, "rough", 0.9), number(how, "air", 1), seed);
            default -> throw new IllegalArgumentException("Nobody knows how to make " + what);
        };
    }

    /** How loud a tenth of a second is where it's loudest, in decibels, so everything else can stay as quiet as it is. */
    static double loudest(float[] in) {
        return 20 * Math.log10(strength(Wave.treble(Wave.highPass(in, 90), 1500, 4), 0.1)); // ears hear deep tones less
    }

    /** How strong a sound is where it's strongest. */
    static double strength(float[] in) {
        return strength(in, 0.03);
    }

    private static double strength(float[] in, double seconds) {
        int step = Wave.samples(seconds);
        double most = 1e-9;
        for (int from = 0; from < in.length; from += step / 2) {
            double sum = 0;
            for (int i = from; i < Math.min(in.length, from + step); i++) sum += in[i] * in[i];
            most = Math.max(most, sum / step);
        }
        return Math.sqrt(most);
    }

    // ---- Files ----

    public static void main(String[] args) throws Throwable {
        long start = System.nanoTime();
        List<Recipe> all = recipes(), chosen = all.stream().filter(recipe -> recipe.kept.isEmpty()).toList();
        if (args.length > 1) {
            List<String> names = List.of(args[1].split(","));
            chosen = chosen.stream().filter(recipe -> names.contains(recipe.boss) || names.contains(recipe.id())).toList();
        }
        Recordings recordings = new Recordings(Path.of(System.getProperty("free", FREE.toString())));
        record Take(Recipe recipe, int number) { }
        List<Take> takes = chosen.stream().flatMap(recipe -> IntStream.range(0, recipe.takes).mapToObj(number -> new Take(recipe, number))).toList();
        Map<Take, float[]> made = new ConcurrentHashMap<>();
        takes.parallelStream().forEach(take -> {
            try {
                made.put(take, make(take.recipe, take.number, recordings));
            } catch (RuntimeException ex) {
                throw new IllegalStateException(take.recipe.id(), ex);
            }
        });
        Path sounds = PACK.resolve("sounds").resolve("boss"), plain = System.getProperty("plain") == null ? null : Path.of(System.getProperty("plain"));
        Ogg ogg = new Ogg(Path.of(args[0]));
        long bytes = 0;
        double seconds = 0;
        for (Take take : takes) {
            float[] sound = made.get(take);
            String file = take.recipe.boss + "/" + take.recipe.files().get(take.number);
            byte[] data = ogg.encode(sound, Wave.RATE, 2.5);
            Files.createDirectories(sounds.resolve(take.recipe.boss));
            Files.write(sounds.resolve(file + ".ogg"), data);
            if (plain != null) Wave.write(plain.resolve(file.replace('/', '.') + ".wav"), sound);
            bytes += data.length;
            seconds += sound.length / (double) Wave.RATE;
        }
        lists(all);
        page(all);
        System.out.printf(Locale.ROOT, "%d sounds in %d files, %.0f seconds long, %d KB, done after %d s%n", chosen.size(), takes.size(), seconds, bytes / 1024, (System.nanoTime() - start) / 1000000000);
        String copy = System.getProperty("copy");
        if (copy != null) {
            for (String file : recordings.used()) {
                Path target = Path.of(copy).resolve(file);
                Files.createDirectories(target.getParent());
                Files.copy(Path.of(System.getProperty("free")).resolve(file), target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** sounds.json, and the captions for players who turned on subtitles. */
    static void lists(List<Recipe> recipes) throws Exception {
        StringBuilder sounds = new StringBuilder("{\n"), captions = new StringBuilder("{\n");
        List<String> files = new ArrayList<>();
        for (int i = 0; i < recipes.size(); i++) {
            Recipe recipe = recipes.get(i);
            String end = i == recipes.size() - 1 ? "\n" : ",\n";
            sounds.append("  \"boss.").append(recipe.id()).append("\": {\"subtitle\": \"jfg.sound.").append(recipe.id()).append("\", \"sounds\": [");
            for (int n = 0; n < recipe.files().size(); n++) {
                String file = recipe.boss + "/" + recipe.files().get(n);
                files.add(file);
                sounds.append(n == 0 ? "" : ", ").append("{\"name\": \"jfg:boss/").append(file).append("\", \"attenuation_distance\": ").append(REACH).append('}');
            }
            sounds.append("]}").append(end);
            captions.append("  \"jfg.sound.").append(recipe.id()).append("\": \"").append(recipe.caption.replace("\"", "\\\"")).append('"').append(end);
        }
        Files.writeString(PACK.resolve("sounds.json"), sounds + "}\n");
        Files.createDirectories(PACK.resolve("lang"));
        Files.writeString(PACK.resolve("lang").resolve("en_us.json"), captions + "}\n");
        Path folder = PACK.resolve("sounds").resolve("boss");
        try (Stream<Path> there = Files.walk(folder)) {
            for (Path file : there.filter(Files::isRegularFile).toList()) {
                String name = folder.relativize(file).toString().replace('\\', '/').replace(".ogg", "");
                if (!files.remove(name)) System.out.println("not used any more: " + file);
            }
        }
        for (String file : files) System.out.println("missing: " + file);
    }

    /** A page to listen to everything. It plays the files in the pack, so it's always up to date. */
    static void page(List<Recipe> recipes) throws Exception {
        StringBuilder rows = new StringBuilder();
        String boss = "";
        for (Recipe recipe : recipes) {
            if (!recipe.boss.equals(boss)) {
                if (!boss.isEmpty()) rows.append("</section>\n");
                boss = recipe.boss;
                rows.append("<section class=\"").append(boss).append("\"><h2>").append(NAMES.get(boss)).append("</h2><button class=\"all\">Play all</button>\n");
            }
            String files = String.join(" ", recipe.files().stream().map(file -> recipe.boss + "/" + file + ".ogg").toList());
            rows.append("<button data-sounds=\"").append(files).append("\"><b>").append(recipe.caption.replace("&", "&amp;").replace("<", "&lt;")).append("</b><span>")
                    .append(recipe.name).append(recipe.files().size() > 1 ? " · " + recipe.files().size() + " versions" : "").append("</span></button>\n");
        }
        Files.writeString(Path.of("previews", "sounds.html"), PAGE.replace("ROWS", rows + "</section>"));
    }

    private static final String PAGE = """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Boss sounds</title><style>
            body{font:16px/1.4 "Segoe UI",Arial,sans-serif;background:#1b252d;color:#eef3f6;margin:0 auto;padding:24px;max-width:1200px}
            h1{margin:0 0 4px}p{margin:0 0 20px;color:#b9c6cf}
            section{border-top:3px solid var(--c);padding:14px 0 26px;display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:8px}
            h2{margin:0;color:var(--c);align-self:center}
            .titan{--c:#7fd6f2}.frost_warden{--c:#a9c8ff}.blood_reaver{--c:#ff8478}.beastmaster{--c:#a5d977}
            button{font:inherit;color:inherit;background:#27343e;border:1px solid #3a4a56;border-radius:6px;padding:9px 12px;text-align:left;cursor:pointer}
            button b,button span{display:block}button span{font-size:13px;color:#b9c6cf}
            button:hover{border-color:var(--c)}button:focus-visible{outline:2px solid var(--c)}button.on{background:var(--c);color:#111}button.on span{color:#222}
            .all{grid-column:-2/-1;justify-self:end}
            </style></head><body><h1>Boss sounds</h1><p>Click one to hear it. If it has more than one version, every click plays the next one, and the game picks one by chance. In the game they get quieter with distance.</p>
            <p id="help" hidden>This viewer can't play the sound files. Open the page in your web browser instead.</p>
            ROWS
            <script>
            const folder = '../pack/assets/jfg/sounds/boss/', player = new Audio(); let queue = [], now = null, pause;
            const stop = () => { clearTimeout(pause); player.pause(); now?.classList.remove('on'); now = null; };
            const next = () => { stop(); now = queue.shift() ?? null; if (!now) return; now.classList.add('on');
              const files = now.dataset.sounds.split(' '), take = +(now.dataset.take ?? 0); now.dataset.take = (take + 1) % files.length; player.src = folder + files[take]; player.play().catch(() => { }); };
            player.onended = () => pause = setTimeout(next, 350);
            player.onerror = () => { queue = []; stop(); document.getElementById('help').hidden = false; };
            document.querySelectorAll('button[data-sounds]').forEach(b => b.onclick = () => { queue = [b]; next(); });
            document.querySelectorAll('.all').forEach(b => b.onclick = () => { if (queue.length) { queue = []; stop(); return; } queue = [...b.parentElement.querySelectorAll('[data-sounds]')]; next(); });
            </script></body></html>
            """;
}
