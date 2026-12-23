package net.playjfg.bosses.warden;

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
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The Frost Warden's switch in /minievent modules. */
public final class WardenModule extends BossModule {

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRewardService rewards;
    private final BossItems items;

    public WardenModule(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRegistry registry,
                        @NotNull BossRewardService rewards, @NotNull BossItems items) {
        super(registry);
        this.plugin = plugin;
        this.config = config;
        this.rewards = rewards;
        this.items = items;
    }

    @Override public @NotNull String id() { return WardenEvent.TYPE_ID; }
    @Override public @NotNull String name() { return "Frost Warden"; }
    @Override public @NotNull String displayName() { return "Frost Warden Boss"; }
    @Override public @NotNull Material icon() { return Material.PACKED_ICE; }
    @Override public @NotNull BossSettings settings() { return config.get().frostWarden; }
    @Override public @NotNull String minionDeathKey() { return "frozen-guard"; }
    @Override public @NotNull List<String> pointKinds() { return List.of("brazier"); }

    @Override
    public @NotNull List<String> description() {
        return List.of("A frozen world boss that stacks Frostbite.", "Top 3 damage dealers get Boss Keys.", "Setup: /boss");
    }

    @Override
    protected @NotNull BossFight createFight(@NotNull String spawnName, @NotNull Location spawn) {
        return new WardenEvent(plugin, config.get().frostWarden, spawnName, spawn, rewards, this);
    }

    /** Frozen Guards drop Embers for the braziers and Frost Shards for crafting. */
    @Override
    public @NotNull List<ItemStack> minionDrops() {
        BossesConfig.WardenItems settings = config.get().frostWarden.items;
        List<ItemStack> drops = new ArrayList<>();
        int embers = settings.emberDrop.roll();
        if (embers > 0) drops.add(items.create(BossItemType.FROST_EMBER).asQuantity(embers));
        int shards = settings.shardDrop.roll();
        if (shards > 0) drops.add(items.create(BossItemType.FROST_SHARD).asQuantity(shards));
        return drops;
    }
}
