package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.ConfigManager;
import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Where the settings are saved: config.yml has menus, database and resource pack, bosses/&lt;boss id&gt;.yml one boss each,
 * custom-items.yml the items, shards-reactor.yml the Shards Reactor and messages.yml every text. Older versions had fewer
 * files or other names, see {@link #splitOldConfig}, {@link #moveOut} and {@link #renameCore}.
 */
public final class ConfigFiles {

    /** Each boss's section in an old config.yml, and its own file now. */
    private static final Map<String, String> BOSS_FILES = new LinkedHashMap<>();

    static {
        BOSS_FILES.put("titan", "titan.yml");
        BOSS_FILES.put("frost-warden", "frost_warden.yml");
        BOSS_FILES.put("blood-reaver", "blood_reaver.yml");
        BOSS_FILES.put("beastmaster", "beastmaster.yml");
    }

    private static final List<String> PROMISED_ITEMS = List.of("<white>Titan Anchor</white>", "<white>Titan's Heart</white>",
            "<aqua>Frozen Core</aqua>", "<red>Bloodstone</red>", "<#d9a066>Beast Heart</#d9a066>");

    private final Path main;
    private final Path bosses;
    private final Path backup;
    private final Path items;
    private final Path reactor;
    private final Path messages;
    private final Path oldFiles;
    private final Logger log;

    public ConfigFiles(@NotNull Path folder, @NotNull Logger log) {
        this.main = folder.resolve("config.yml");
        this.bosses = folder.resolve("bosses");
        this.backup = folder.resolve("config-before-split.yml");
        this.items = folder.resolve("custom-items.yml");
        this.reactor = folder.resolve("shards-reactor.yml");
        this.messages = folder.resolve("messages.yml");
        this.oldFiles = folder.resolve("old-configs");
        this.log = log;
    }

    /**
     * Reads every file into new settings, and writes missing ones with their defaults.
     * If one of them is broken this throws, and settings loaded earlier aren't touched.
     */
    public @NotNull BossesConfig load() throws IOException {
        Files.createDirectories(bosses);
        splitOldConfig();
        cleanBossFiles();
        moveArmor();
        moveOut();
        renameCore();
        Map<?, ?> texts = readIfThere(messages); // first, so a broken file is noticed before anything else is written

        BossesConfig fresh = new BossesConfig();
        BossesConfig config = open(BossesConfig.class, main, fresh);
        config.titan = open(BossesConfig.Titan.class, file("titan"), fresh.titan);
        config.frostWarden = open(BossesConfig.FrostWarden.class, file("frost-warden"), fresh.frostWarden);
        config.bloodReaver = open(BossesConfig.BloodReaver.class, file("blood-reaver"), fresh.bloodReaver);
        config.beastmaster = open(BossesConfig.Beastmaster.class, file("beastmaster"), fresh.beastmaster);
        config.customItems = open(CustomItems.class, items, fresh.customItems);
        config.reactor = open(ReactorSettings.class, reactor, fresh.reactor);
        config.linkItems();
        if (config.frostWarden.speedUpOldDefaults()) config.frostWarden.save();

        String complete = MessagesFile.apply(config, fresh, texts);
        if (!Files.exists(messages) || !complete.equals(Files.readString(messages, StandardCharsets.UTF_8))) writeText(messages, complete);
        return config;
    }

    private @NotNull Path file(@NotNull String section) {
        return bosses.resolve(BOSS_FILES.get(section));
    }

    private static <T extends OkaeriConfig> @NotNull T open(@NotNull Class<T> type, @NotNull Path file, @NotNull T fresh) throws IOException {
        boolean existed = Files.exists(file);
        Map<?, ?> saved = existed ? read(file) : Map.of();
        try {
            T config = ConfigManager.create(type, it -> {
                it.withConfigurer(new YamlSnakeYamlConfigurer());
                it.withBindFile(file);
                it.withRemoveOrphans(true);
                it.saveDefaults();
                it.load(true);
            });
            if (existed && ConfigTree.fillMissing(config, fresh, saved)) config.save();
            return config;
        } catch (RuntimeException ex) {
            throw new IOException(file.getFileName() + ": " + ex.getMessage(), ex); // say which file it is
        }
    }

    /**
     * Moves each boss out of an old config.yml into its own file, with all its values. The old config.yml is
     * kept as config-before-split.yml. A boss that already has its own file keeps that one.
     */
    private void splitOldConfig() throws IOException {
        if (!Files.exists(main)) return;
        Map<String, Object> sections = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : read(main).entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (BOSS_FILES.containsKey(key) && entry.getValue() instanceof Map<?, ?> values) sections.put(key, values);
        }
        if (sections.isEmpty()) return;
        for (Object section : sections.values()) dropUnused((Map<?, ?>) section);

        if (!Files.exists(backup)) Files.copy(main, backup);
        for (Map.Entry<String, Object> section : sections.entrySet()) {
            Path file = file(section.getKey());
            if (Files.exists(file)) {
                log.warning(section.getKey() + " is in config.yml, but bosses/" + file.getFileName() + " already exists, so that file is used.");
                continue;
            }
            write(file, section.getValue());
            log.info("Moved " + section.getKey() + " from config.yml to bosses/" + file.getFileName());
        }
        // config.yml loses these sections when it's saved after loading.
    }

    /** The config library only forgets unused settings at the top of a file, not inside a section. */
    private void cleanBossFiles() throws IOException {
        for (String name : BOSS_FILES.values()) {
            Path file = bosses.resolve(name);
            if (!Files.exists(file)) continue;
            Map<?, ?> boss = read(file);
            if (!dropUnused(boss)) continue;
            write(file, boss); // the comments come back when it's saved after loading
            log.info("Removed settings that aren't used anymore from bosses/" + name);
        }
    }

    /**
     * Settings of older versions that nothing reads anymore: those of the first Titan, the items that bosses
     * gave before they only ran commands, the Coolant Cell, and the hit sounds, which are with all other sounds now.
     *
     * @return true if there were any
     */
    @SuppressWarnings("unchecked")
    private static boolean dropUnused(@NotNull Map<?, ?> boss) {
        boolean changed = boss.remove("titan-awakening") != null | boss.remove("titan-anchor") != null | boss.remove("voice") != null;
        for (String body : List.of("boss", "beast")) {
            if (boss.get(body) instanceof Map<?, ?> stats) changed |= stats.remove("hit-sounds") != null | stats.remove("crit-sounds") != null;
        }
        if (boss.get("body") instanceof Map<?, ?> body) changed |= body.remove("axe-particles") != null;
        if (boss.get("rewards") instanceof Map<?, ?> rewards) {
            changed |= rewards.remove("anchor-chance") != null | rewards.remove("item-chances") != null;
        }
        if (boss.get("messages") instanceof Map<?, ?> messages) {
            changed |= messages.remove("anchor-received") != null | messages.remove("bar") != null
                    | messages.remove("item-received") != null;
            if (messages.get("start") instanceof List<?> start) {
                List<Object> lines = (List<Object>) start;
                List<Object> before = List.copyOf(lines);
                lines.replaceAll(line -> line instanceof String text ? withoutPromisedItem(text) : line);
                changed |= !lines.equals(before);
            }
        }
        if (boss.get("items") instanceof Map<?, ?> items) {
            changed |= items.remove("coolant-cell") != null | items.remove("coolant") != null;
            if (items.get("recipes") instanceof Map<?, ?> recipes) changed |= recipes.remove("coolant-cell") != null;
            if (items.get("frozen-core") instanceof Map<?, ?> core && core.get("lore") instanceof List<?> lore) {
                changed |= Collections.replaceAll((List<Object>) lore, "<gray>and to craft a <aqua>Coolant Cell</aqua>.",
                        "<gray>and to craft the <aqua>Frost Warden Helmet</aqua>.");
            }
        }
        return changed;
    }

    /**
     * All four armor pieces used to be the Titan's. Now every boss has one, so their settings move to the other files,
     * and the Titan Stand's settings get its new name.
     */
    @SuppressWarnings("unchecked")
    private void moveArmor() throws IOException {
        Path titanFile = file("titan");
        if (!Files.exists(titanFile)) return;
        Map<Object, Object> titan = (Map<Object, Object>) read(titanFile);
        if (!(titan.get("items") instanceof Map<?, ?> some)) return;
        Map<Object, Object> items = (Map<Object, Object>) some;
        Map<Object, Object> recipes = items.get("recipes") instanceof Map<?, ?> known ? (Map<Object, Object>) known : new LinkedHashMap<>();
        if (!items.containsKey("titan-helmet") && !items.containsKey("titan-leggings") && !items.containsKey("titan-boots")
                && !items.containsKey("titan-stand") && !recipes.containsKey("titan-armor")) return;

        // The other files first: if this stops halfway, the next start does it again and nothing is lost.
        Object craftable = recipes.get("titan-armor");
        moveArmor(items.get("titan-helmet"), "Titan Helmet", "frost-warden", "warden-helmet", new BossesConfig.WardenItems().wardenHelmet, craftable);
        moveArmor(items.get("titan-leggings"), "Titan Leggings", "blood-reaver", "reaver-leggings", new BossesConfig.ReaverItems().reaverLeggings, craftable);
        moveArmor(items.get("titan-boots"), "Titan Boots", "beastmaster", "beastmaster-boots", new BossesConfig.BeastmasterItems().beastmasterBoots, craftable);

        for (String piece : List.of("titan-helmet", "titan-leggings", "titan-boots")) items.remove(piece);
        rename(items, "titan-stand", "shards-reactor");
        rename(recipes, "titan-stand", "shards-reactor");
        rename(recipes, "titan-armor", "titan-chestplate");
        write(titanFile, titan);
        log.info("Every boss has its own armor piece now: moved the helmet, leggings and boots out of bosses/titan.yml");
    }

    @SuppressWarnings("unchecked")
    private void moveArmor(@Nullable Object saved, @NotNull String oldName, @NotNull String section, @NotNull String key,
                           @NotNull BossesConfig.ItemSettings defaults, @Nullable Object craftable) throws IOException {
        Path file = file(section);
        Map<Object, Object> boss = Files.exists(file) ? (Map<Object, Object>) read(file) : new LinkedHashMap<>();
        Map<Object, Object> items = (Map<Object, Object>) boss.computeIfAbsent("items", k -> new LinkedHashMap<>());
        Map<Object, Object> recipes = (Map<Object, Object>) items.computeIfAbsent("recipes", k -> new LinkedHashMap<>());
        if (saved instanceof Map<?, ?> piece && !items.containsKey(key)) {
            Map<Object, Object> moved = new LinkedHashMap<>(piece);
            // A name nobody changed becomes the new one.
            if (!(piece.get("display-name") instanceof String name)
                    || name.equals("<gradient:#8e9aa6:#e8f4ff>" + oldName + "</gradient>")) moved.put("display-name", defaults.displayName);
            moved.put("lore", piece.get("lore") instanceof List<?> lore
                    ? new ArrayList<>(lore.stream().map(line -> BossesConfig.renamed(String.valueOf(line))).toList())
                    : new ArrayList<>(defaults.lore));
            items.put(key, moved);
        }
        if (craftable != null) recipes.putIfAbsent(key, craftable);
        write(file, boss);
    }

    /** Everything keeps its place. If the new name is already there, that one stays. */
    private static void rename(@NotNull Map<Object, Object> settings, @NotNull String from, @NotNull String to) {
        if (settings.get(from) == null || settings.containsKey(to)) {
            settings.remove(from);
            return;
        }
        Map<Object, Object> before = new LinkedHashMap<>(settings);
        settings.clear();
        before.forEach((key, value) -> settings.put(from.equals(key) ? to : key, value));
    }

    // ---- Everything out of the boss files ----

    /**
     * Items, the Shards Reactor, its menu and all messages used to be in the boss files and config.yml. This moves saved
     * values to the files they belong to now. The old files are kept in old-configs. The new files are written first: if
     * this stops halfway, the next start does the rest, and a value that's already there is never replaced.
     */
    private void moveOut() throws IOException {
        Map<String, Map<Object, Object>> old = new LinkedHashMap<>();
        for (String section : BOSS_FILES.keySet()) old.put(section, readIfThere(file(section)));
        Map<Object, Object> shared = readIfThere(main), newItems = readIfThere(items), newReactor = readIfThere(reactor),
                newMessages = readIfThere(messages);
        String before = yaml().dump(List.of(shared, new ArrayList<>(old.values()), newItems, newReactor));

        Map<Object, Object> titan = old.get("titan");
        if (!titan.isEmpty() && !(titan.get("settings-version") instanceof Number version && version.intValue() >= 3)) {
            if (titan.get("items") instanceof Map<?, ?> saved) {
                for (String key : List.of("shards-reactor", "titan-chestplate", "generator")) renameIn(saved.get(key));
            }
            titan.put("settings-version", 3);
        }
        moveReactor(titan, shared, newItems, newReactor, newMessages);
        for (Map.Entry<String, Map<Object, Object>> boss : old.entrySet()) {
            if (boss.getValue().get("messages") instanceof Map<?, ?> texts) {
                Object cannotPlace = texts.remove("cannot-place"); // there's one for all items now, taken from the Titan
                if (boss.getKey().equals("titan") && cannotPlace != null && !cannotPlace.equals("<red>Titan items can't be placed.")) {
                    section(newMessages, "items").putIfAbsent("cannot-place", cannotPlace);
                }
            }
            if (!(boss.getValue().remove("items") instanceof Map<?, ?> saved)) continue;
            saved.keySet().removeIf(key -> String.valueOf(key).endsWith("-trophy") || "trophy-date-format".equals(key));
            fill(section(newItems, boss.getKey()), saved);
        }

        // Every text, from wherever it was saved.
        Map<String, Map<?, ?>> sources = new LinkedHashMap<>(old);
        sources.put("items", newItems);
        sources.put("shards-reactor", newReactor);
        if (shared.get("resource-pack") instanceof Map<?, ?> pack) sources.put("resource-pack", pack);
        for (ConfigTree.Entry text : MessagesFile.entries(new BossesConfig(), new BossesConfig())) {
            List<String> path = text.path();
            Map<?, ?> source = sources.get(path.getFirst());
            if (source == null) continue;
            Object holder = MessagesFile.find(source, path.subList(1, path.size() - 1));
            if (!(holder instanceof Map<?, ?> values)) continue;
            if (text.field() == null) continue; // its texts come one by one
            Object value = values.remove(path.getLast());
            if (value == null) continue;
            Map<Object, Object> target = newMessages;
            for (String key : path.subList(0, path.size() - 1)) target = section(target, key);
            target.putIfAbsent(path.getLast(), value);
        }
        for (Map<Object, Object> boss : old.values()) boss.remove("messages");

        if (yaml().dump(List.of(shared, new ArrayList<>(old.values()), newItems, newReactor)).equals(before)) return;
        keepOldFiles();
        if (!newItems.isEmpty()) write(items, newItems);
        if (!newReactor.isEmpty()) write(reactor, newReactor);
        if (!newMessages.isEmpty()) write(messages, newMessages);
        if (!shared.isEmpty()) write(main, shared);
        for (Map.Entry<String, Map<Object, Object>> boss : old.entrySet()) {
            if (!boss.getValue().isEmpty()) write(file(boss.getKey()), boss.getValue());
        }
        log.info("Moved items to custom-items.yml, the Shards Reactor to shards-reactor.yml, its menu to config.yml and all texts to messages.yml."
                + " The files as they were are in the old-configs folder.");
    }

    /**
     * The Summoning Eye was called Boss Summoning Core before. The custom items are written last: they're what starts this,
     * so if it stops halfway, the next start does it again.
     */
    @SuppressWarnings("unchecked")
    private void renameCore() throws IOException {
        Map<Object, Object> saved = readIfThere(items);
        if (!(saved.get("general") instanceof Map<?, ?> values) || !values.containsKey("boss-summoning-core")) return;
        Map<Object, Object> general = (Map<Object, Object>) values, shared = readIfThere(main), texts = readIfThere(messages);

        if (texts.get("summoning") instanceof Map<?, ?> summoning) {
            renameIn(summoning);
            rename((Map<Object, Object>) summoning, "no-core", "no-eye");
            write(messages, texts);
        }
        if (MessagesFile.find(shared, List.of("menus", "boss-items", "slots")) instanceof Map<?, ?> slots) {
            rename((Map<Object, Object>) slots, "boss_summoning_core", "summoning_eye");
            write(main, shared);
        }
        if (general.get("boss-summoning-core") instanceof Map<?, ?> item) {
            renameIn(item);
            lookLikeEye((Map<Object, Object>) item);
        }
        rename(general, "boss-summoning-core", "summoning-eye");
        if (general.get("recipes") instanceof Map<?, ?> recipes) rename((Map<Object, Object>) recipes, "boss-summoning-core", "summoning-eye");
        write(items, saved);
        log.info("The Boss Summoning Core is called Summoning Eye now: renamed it in custom-items.yml, config.yml and messages.yml");
    }

    /** Only if it still has the look of the core. Then the missing setting gets the new default. */
    private static void lookLikeEye(@NotNull Map<Object, Object> item) {
        boolean core = String.valueOf(item.get("material")).toUpperCase(Locale.ROOT).endsWith("HEAVY_CORE");
        if (core && item.get("item-model") instanceof String model && model.isBlank()) item.remove("item-model");
    }

    /** What the Titan's file had for all bosses: the Shards Reactor and the item that summons them. */
    private static void moveReactor(@NotNull Map<Object, Object> titan, @NotNull Map<Object, Object> shared, @NotNull Map<Object, Object> newItems,
                                    @NotNull Map<Object, Object> newReactor, @NotNull Map<Object, Object> newMessages) {
        if (!(titan.get("items") instanceof Map<?, ?> saved)) return;
        if (saved.remove("shards-reactor") instanceof Map<?, ?> item) section(newItems, "general").putIfAbsent("shards-reactor", item);
        if (saved.get("recipes") instanceof Map<?, ?> recipes) {
            Map<Object, Object> target = section(section(newItems, "general"), "recipes");
            Object enabled = recipes.get("enabled"), reactor = recipes.remove("shards-reactor"), core = recipes.remove("titan-summoning-core");
            if (enabled != null) target.putIfAbsent("enabled", enabled);
            if (reactor != null) target.putIfAbsent("shards-reactor", reactor);
            if (core != null) target.putIfAbsent("summoning-eye", core);
        }

        // The Summoning Eye replaces it. Its texts were about the Titan only, so just the look is kept.
        if (saved.remove("titan-summoning-core") instanceof Map<?, ?> core) {
            Map<Object, Object> look = new LinkedHashMap<>();
            for (String key : List.of("material", "glow", "item-model")) {
                if (core.get(key) != null) look.put(key, core.get(key));
            }
            lookLikeEye(look);
            section(newItems, "general").putIfAbsent("summoning-eye", look);
        }
        if (saved.remove("summoning") instanceof Map<?, ?> summoning && summoning.get("max-distance") instanceof Number distance
                && distance.doubleValue() != 48) { // the old default, the new one is "anywhere"
            section(section(newItems, "general"), "summoning").putIfAbsent("max-distance", distance);
        }

        if (!(saved.remove("generator") instanceof Map<?, ?> generator)) return;
        if (generator.remove("menu") instanceof Map<?, ?> menu) {
            for (String text : List.of("picked-up", "wrong-item")) {
                if (menu.get(text) != null) section(newMessages, "shards-reactor").putIfAbsent(text, menu.get(text));
            }
            Map<Object, Object> target = section(section(shared, "menus"), "shards-reactor");
            for (String key : List.of("title", "filled-lore")) {
                if (menu.get(key) != null) target.putIfAbsent(key, menu.get(key));
            }
            for (String button : List.of("collect", "empty", "pick-up")) {
                for (String key : List.of("icon", "name", "lore")) {
                    Object value = menu.get(button + "-" + key);
                    if (value != null) section(target, button).putIfAbsent(key, value);
                }
            }
        }
        fill(newReactor, generator);
    }

    /** Adds what isn't there yet. */
    private static void fill(@NotNull Map<Object, Object> target, @NotNull Map<?, ?> values) {
        values.forEach(target::putIfAbsent);
    }

    @SuppressWarnings("unchecked")
    private static @NotNull Map<Object, Object> section(@NotNull Map<Object, Object> values, @NotNull String key) {
        if (values.get(key) instanceof Map<?, ?> there) return (Map<Object, Object>) there;
        Map<Object, Object> made = new LinkedHashMap<>();
        values.put(key, made);
        return made;
    }

    /** New names in the texts of a section and everything in it. */
    @SuppressWarnings("unchecked")
    private static void renameIn(@Nullable Object values) {
        if (values instanceof Map<?, ?> section) {
            ((Map<Object, Object>) section).replaceAll((key, value) -> value instanceof String text ? BossesConfig.renamed(text) : value);
            section.values().forEach(ConfigFiles::renameIn);
        } else if (values instanceof List<?> lines) {
            ((List<Object>) lines).replaceAll(line -> line instanceof String text ? BossesConfig.renamed(text) : line);
        }
    }

    private void keepOldFiles() throws IOException {
        Files.createDirectories(oldFiles.resolve("bosses"));
        keep(main, oldFiles.resolve("config.yml"));
        for (String name : BOSS_FILES.values()) keep(bosses.resolve(name), oldFiles.resolve("bosses").resolve(name));
    }

    /** Never over an older copy: that's the one from before anything was moved. */
    private static void keep(@NotNull Path file, @NotNull Path copy) throws IOException {
        if (Files.exists(file) && !Files.exists(copy)) Files.copy(file, copy);
    }

    @SuppressWarnings("unchecked")
    private static @NotNull Map<Object, Object> readIfThere(@NotNull Path file) throws IOException {
        if (!Files.exists(file)) return new LinkedHashMap<>();
        Map<Object, Object> values = (Map<Object, Object>) read(file);
        return values.isEmpty() ? new LinkedHashMap<>() : values;
    }

    /** The default start messages promised an item to the best player. */
    private static @NotNull String withoutPromisedItem(@NotNull String line) {
        for (String promise : PROMISED_ITEMS) line = line.replace(" and a " + promise + ".", ".");
        return line;
    }

    private static void write(@NotNull Path file, @NotNull Object values) throws IOException {
        writeText(file, yaml().dump(values));
    }

    private static void writeText(@NotNull Path file, @NotNull String text) throws IOException {
        // Under another name first, so a crash can't leave half a file that looks finished.
        Path unfinished = file.resolveSibling(file.getFileName() + ".new");
        Files.writeString(unfinished, text, StandardCharsets.UTF_8);
        Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static @NotNull Map<?, ?> read(@NotNull Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return yaml().load(reader) instanceof Map<?, ?> values ? values : Map.of();
        } catch (RuntimeException ex) {
            throw new IOException(file.getFileName() + ": " + ex.getMessage(), ex);
        }
    }

    private static @NotNull Yaml yaml() {
        DumperOptions style = new DumperOptions();
        style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        return new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(style), style);
    }
}
