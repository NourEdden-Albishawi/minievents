package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.ConfigManager;
import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.jetbrains.annotations.NotNull;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Where the settings are saved: config.yml has what every boss shares, and bosses/&lt;boss id&gt;.yml has
 * one boss with its items. Older versions kept everything in config.yml, see {@link #splitOldConfig}.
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

    private final Path main;
    private final Path bosses;
    private final Path backup;
    private final Logger log;

    public ConfigFiles(@NotNull Path folder, @NotNull Logger log) {
        this.main = folder.resolve("config.yml");
        this.bosses = folder.resolve("bosses");
        this.backup = folder.resolve("config-before-split.yml");
        this.log = log;
    }

    /**
     * Reads every file into new settings, and writes missing ones with their defaults.
     * If one of them is broken this throws, and settings loaded earlier aren't touched.
     */
    public @NotNull BossesConfig load() throws IOException {
        Files.createDirectories(bosses);
        splitOldConfig();

        BossesConfig config = open(BossesConfig.class, main);
        config.titan = open(BossesConfig.Titan.class, file("titan"));
        config.frostWarden = open(BossesConfig.FrostWarden.class, file("frost-warden"));
        config.bloodReaver = open(BossesConfig.BloodReaver.class, file("blood-reaver"));
        config.beastmaster = open(BossesConfig.Beastmaster.class, file("beastmaster"));

        // Values that are new, or have to change once, since the files were saved.
        boolean renamed = config.renameTitanStand();
        boolean warden = config.frostWarden.speedUpOldDefaults() | config.frostWarden.addMissingEntries();
        if (renamed) config.titan.save();
        if (renamed || warden) config.frostWarden.save();
        if (config.bloodReaver.addMissingEntries()) config.bloodReaver.save();
        if (config.beastmaster.addMissingEntries()) config.beastmaster.save();
        return config;
    }

    private @NotNull Path file(@NotNull String section) {
        return bosses.resolve(BOSS_FILES.get(section));
    }

    private static <T extends OkaeriConfig> @NotNull T open(@NotNull Class<T> type, @NotNull Path file) throws IOException {
        try {
            return ConfigManager.create(type, it -> {
                it.withConfigurer(new YamlSnakeYamlConfigurer());
                it.withBindFile(file);
                it.withRemoveOrphans(true);
                it.saveDefaults();
                it.load(true);
            });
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
        if (sections.get("titan") instanceof Map<?, ?> titan) dropUnused(titan);

        if (!Files.exists(backup)) Files.copy(main, backup);
        for (Map.Entry<String, Object> section : sections.entrySet()) {
            Path file = file(section.getKey());
            if (Files.exists(file)) {
                log.warning(section.getKey() + " is in config.yml, but bosses/" + file.getFileName() + " already exists, so that file is used.");
                continue;
            }
            // Under another name first, so a crash can't leave half a file that looks finished.
            Path unfinished = file.resolveSibling(file.getFileName() + ".new");
            Files.writeString(unfinished, yaml().dump(section.getValue()), StandardCharsets.UTF_8);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
            log.info("Moved " + section.getKey() + " from config.yml to bosses/" + file.getFileName());
        }
        // config.yml loses these sections when it's saved after loading.
    }

    /** Settings of the first Titan that nothing reads anymore. */
    private static void dropUnused(@NotNull Map<?, ?> titan) {
        titan.remove("titan-awakening");
        titan.remove("titan-anchor");
        if (titan.get("rewards") instanceof Map<?, ?> rewards) rewards.remove("anchor-chance");
        if (titan.get("messages") instanceof Map<?, ?> messages) {
            messages.remove("anchor-received");
            messages.remove("bar");
        }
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
