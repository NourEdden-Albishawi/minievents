package net.playjfg.bosses.reaver;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossModule;
import net.playjfg.bosses.core.BossRegistry;
import net.playjfg.bosses.core.BossSettings;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.reward.BossRewardService;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.PigZombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Supplier;

/** The Blood Reaver's switch in /minievent modules. */
public final class ReaverModule extends BossModule implements Listener {

    /** How far a zombified piglin's call for help reaches, with room to spare. */
    private static final double CALL_RANGE = 48;

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRewardService rewards;
    private final BossItems items;

    public ReaverModule(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRegistry registry,
                        @NotNull BossRewardService rewards, @NotNull BossItems items) {
        super(registry);
        this.plugin = plugin;
        this.config = config;
        this.rewards = rewards;
        this.items = items;
    }

    @Override public @NotNull String id() { return ReaverEvent.TYPE_ID; }
    @Override public @NotNull String name() { return "Blood Reaver"; }
    @Override public @NotNull String displayName() { return "Blood Reaver Boss"; }
    @Override public @NotNull Material icon() { return Material.NETHERITE_AXE; }
    @Override public @NotNull BossSettings settings() { return config.get().bloodReaver; }
    @Override public @NotNull String minionDeathKey() { return "blood-thrall"; }

    @Override
    public @NotNull List<String> description() {
        return List.of("A world boss that speeds up with every hit.", "Top 3 damage dealers get Boss Keys.", "Setup: /boss");
    }

    @Override
    protected @NotNull BossFight createFight(@NotNull String spawnName, @NotNull Location spawn) {
        return new ReaverEvent(plugin, config.get().bloodReaver, spawnName, spawn, rewards, this);
    }

    @Override
    public @NotNull List<ItemStack> minionDrops() {
        int shards = config.get().bloodReaver.items.shardDrop.roll();
        return shards > 0 ? List.of(items.create(BossItemType.BLOOD_SHARD).asQuantity(shards)) : List.of();
    }

    /**
     * Angry zombified piglins call every other one nearby to help. Wild ones near the arena stay out of the fight.
     * Compares with the arena's spawn, because the boss itself may be on another thread.
     */
    @EventHandler(ignoreCancelled = true)
    public void onCallForHelp(@NotNull EntityTargetEvent event) {
        if (event.getReason() != EntityTargetEvent.TargetReason.TARGET_ATTACKED_NEARBY_ENTITY) return;
        if (!(event.getEntity() instanceof PigZombie piglin)) return;
        BossFight fight = activeFight();
        if (fight == null) return;
        Location arena = fight.getAnchorLocation(), at = piglin.getLocation();
        double range = Math.max(0, settings().boss().leashRadius) + CALL_RANGE;
        if (at.getWorld().equals(arena.getWorld()) && at.distanceSquared(arena) <= range * range) event.setCancelled(true);
    }
}
