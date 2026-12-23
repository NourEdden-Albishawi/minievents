package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The loot spawners the Titan drops during its Shattered Core. They are real spawner blocks tagged in their
 * own block data, so the mining debuffs still work after a restart.
 */
public final class TitanSpawners {

    public static final NamespacedKey LOOT_TAG = new NamespacedKey("bosses", "titan_spawner");

    private TitanSpawners() {}

    /** Places loot spawners at random spots around the center. Must run on the center's region thread. */
    public static int place(@NotNull Plugin plugin, @NotNull BossesConfig.LootSpawners settings, @NotNull Location center) {
        return place(plugin, settings, center, List.of());
    }

    /** Places loot spawners at fixed spots set with /boss setpoint, or at random spots if there are none. */
    public static int place(@NotNull Plugin plugin, @NotNull BossesConfig.LootSpawners settings, @NotNull Location center,
                            @NotNull List<Location> fixed) {
        int min = Math.max(0, settings.minCount);
        int max = Math.max(min, settings.maxCount);
        int wanted = ThreadLocalRandom.current().nextInt(min, max + 1);
        EntityType type = entityType(settings.entityType);
        if (!fixed.isEmpty()) {
            List<Location> spots = new ArrayList<>(fixed);
            Collections.shuffle(spots);
            int placed = 0;
            for (Location at : spots) {
                if (placed >= wanted) break;
                if (!Bukkit.isOwnedByCurrentRegion(at)) continue;
                Block spot = at.getBlock();
                if (!spot.isPassable()) continue;
                placeAt(plugin, settings, spot, type);
                placed++;
            }
            return placed;
        }
        int placed = 0;

        for (int attempt = 0; attempt < wanted * 6 && placed < wanted; attempt++) {
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            double distance = ThreadLocalRandom.current().nextDouble(
                    Math.max(1, settings.minDistance), Math.max(settings.minDistance + 0.1, settings.maxDistance));
            Location at = center.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
            if (!Bukkit.isOwnedByCurrentRegion(at)) continue;

            Block spot = findSpot(at);
            if (spot == null) continue;

            placeAt(plugin, settings, spot, type);
            placed++;
        }
        return placed;
    }

    private static void placeAt(@NotNull Plugin plugin, @NotNull BossesConfig.LootSpawners settings,
                                @NotNull Block spot, @NotNull EntityType type) {
        spot.setType(Material.SPAWNER, false);
        if (spot.getState(false) instanceof CreatureSpawner spawner) {
            spawner.setSpawnedType(type);
            spawner.getPersistentDataContainer().set(LOOT_TAG, PersistentDataType.BYTE, (byte) 1);
            spawner.update(true, false);
        }
        spot.getWorld().spawnParticle(Particle.BLOCK, spot.getLocation().add(0.5, 0.5, 0.5), 30, 0.4, 0.6, 0.4,
                Material.IRON_BLOCK.createBlockData());
        spot.getWorld().playSound(spot.getLocation(), Sound.BLOCK_ANVIL_PLACE, 1.5f, 0.6f);
        scheduleRemoval(plugin, settings, spot.getLocation());
    }

    /** An air block standing on solid ground near the boss's height, or null. */
    private static @Nullable Block findSpot(@NotNull Location at) {
        int x = at.getBlockX(), z = at.getBlockZ(), base = at.getBlockY();
        for (int y = base + 3; y >= base - 4; y--) {
            Block block = at.getWorld().getBlockAt(x, y, z);
            if (block.getType().isAir() && block.getRelative(0, -1, 0).isSolid() && block.getRelative(0, 1, 0).getType().isAir()) {
                return block;
            }
        }
        return null;
    }

    private static void scheduleRemoval(@NotNull Plugin plugin, @NotNull BossesConfig.LootSpawners settings, @NotNull Location at) {
        if (settings.removeAfterMinutes <= 0) return;
        Bukkit.getRegionScheduler().runDelayed(plugin, at, task -> {
            Block block = at.getBlock();
            if (isLoot(block)) block.setType(Material.AIR, false);
        }, settings.removeAfterMinutes * 60L * 20L);
    }

    public static boolean isLoot(@NotNull Block block) {
        if (block.getType() != Material.SPAWNER) return false;
        BlockState state = block.getState(false);
        return state instanceof CreatureSpawner spawner && spawner.getPersistentDataContainer().has(LOOT_TAG);
    }

    /** A spawner item that places a spawner of the same mob type. */
    public static @NotNull ItemStack item(@Nullable EntityType type) {
        ItemStack stack = new ItemStack(Material.SPAWNER);
        stack.editMeta(meta -> {
            if (type != null && meta instanceof BlockStateMeta stateMeta && stateMeta.getBlockState() instanceof CreatureSpawner spawner) {
                spawner.setSpawnedType(type);
                stateMeta.setBlockState(spawner);
            }
        });
        return stack;
    }

    public static @NotNull EntityType entityType(@Nullable String name) {
        if (name != null) {
            try {
                EntityType type = EntityType.valueOf(name.trim().toUpperCase());
                if (type.isSpawnable() && type.isAlive()) return type;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return EntityType.IRON_GOLEM;
    }
}
