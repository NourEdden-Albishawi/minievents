package net.playjfg.bosses.titan;

import net.playjfg.bosses.config.BossesConfig;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Titan loot spawners: Mining Fatigue and Blindness while someone is breaking one,
 * and the spawner item (and/or commands) when it breaks.
 */
public final class TitanSpawnerListener implements Listener {

    /** Long enough to cover a full break; removed as soon as the player stops or finishes. */
    private static final int DEBUFF_TICKS = 20 * 60;

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;

    public TitanSpawnerListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(ignoreCancelled = true)
    public void onStartBreaking(BlockDamageEvent event) {
        if (!TitanSpawners.isLoot(event.getBlock())) return;
        BossesConfig.LootSpawners settings = config.get().titan.shatteredCore.lootSpawners;
        Player player = event.getPlayer();
        if (settings.miningFatigueLevel > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, DEBUFF_TICKS, settings.miningFatigueLevel - 1, false, false, true));
        }
        if (settings.blindness) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, DEBUFF_TICKS, 0, false, false, true));
        }
    }

    @EventHandler
    public void onStopBreaking(BlockDamageAbortEvent event) {
        if (TitanSpawners.isLoot(event.getBlock())) clearDebuffs(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!TitanSpawners.isLoot(block)) return;
        BossesConfig.LootSpawners settings = config.get().titan.shatteredCore.lootSpawners;
        Player player = event.getPlayer();

        EntityType type = block.getState(false) instanceof CreatureSpawner spawner ? spawner.getSpawnedType() : null;
        event.setExpToDrop(0);
        event.setDropItems(false);
        clearDebuffs(player);

        if (settings.dropItem) {
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), TitanSpawners.item(type));
        }
        if (settings.breakCommands != null && !settings.breakCommands.isEmpty()) {
            String typeName = type == null ? "unknown" : type.name().toLowerCase(Locale.ROOT);
            String name = player.getName();
            Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
                for (String command : settings.breakCommands) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", name).replace("%type%", typeName));
                }
            });
        }
    }

    private static void clearDebuffs(@NotNull Player player) {
        removeIfOurs(player, PotionEffectType.MINING_FATIGUE);
        removeIfOurs(player, PotionEffectType.BLINDNESS);
    }

    /** Only removes the long hidden-particle effect we gave, not one from somewhere else (like an elder guardian). */
    private static void removeIfOurs(@NotNull Player player, @NotNull PotionEffectType type) {
        PotionEffect effect = player.getPotionEffect(type);
        if (effect != null && !effect.hasParticles() && effect.getDuration() <= DEBUFF_TICKS) {
            player.removePotionEffect(type);
        }
    }
}
