package net.playjfg.minievents.api.config;

import eu.okaeri.configs.ConfigManager;
import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.schema.GenericsDeclaration;
import eu.okaeri.configs.serdes.DeserializationData;
import eu.okaeri.configs.serdes.ObjectSerializer;
import eu.okaeri.configs.serdes.SerializationData;
import eu.okaeri.configs.yaml.snakeyaml.YamlSnakeYamlConfigurer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

public final class ConfigLoader {

    private ConfigLoader() {}

    public static <T extends OkaeriConfig> @NotNull T load(@NotNull Path file, @NotNull Class<T> configClass) {
        return ConfigManager.create(configClass, it -> {
            it.withConfigurer(new YamlSnakeYamlConfigurer(), registry ->
                    registry.register(new LocationSerializer())
            );
            it.withBindFile(file);
            it.withRemoveOrphans(true);
            it.saveDefaults();
            it.load(true);
        });
    }

    private static final class LocationSerializer implements ObjectSerializer<Location> {

        @Override
        public boolean supports(@NotNull Class<? super Location> type) {
            return Location.class.isAssignableFrom(type);
        }

        @Override
        public void serialize(@NotNull Location loc, @NotNull SerializationData data, @NotNull GenericsDeclaration generics) {
            if (loc.getWorld() == null) return;
            data.setValue(loc.getWorld().getName() + ";" + loc.getX() + ";" + loc.getY() + ";" + loc.getZ() + ";" + loc.getYaw() + ";" + loc.getPitch());
        }

        @Override
        public Location deserialize(@NotNull DeserializationData data, @NotNull GenericsDeclaration generics) {
            String raw = data.getValue(String.class);
            if (raw == null || raw.isEmpty()) return null;

            String[] parts = raw.split(";");
            World world = Bukkit.getWorld(parts[0]);
            if (world == null) return null;

            double x = Double.parseDouble(parts[1]);
            double y = Double.parseDouble(parts[2]);
            double z = Double.parseDouble(parts[3]);
            float yaw = parts.length > 4 ? Float.parseFloat(parts[4]) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5]) : 0f;
            return new Location(world, x, y, z, yaw, pitch);
        }
    }
}
