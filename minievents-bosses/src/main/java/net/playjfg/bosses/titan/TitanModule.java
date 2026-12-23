package net.playjfg.bosses.titan;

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

import java.util.List;
import java.util.function.Supplier;

/** The Titan's switch in /minievent modules, and what makes its fights different. */
public final class TitanModule extends BossModule {

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRewardService rewards;
    private final BossItems items;

    public TitanModule(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRegistry registry,
                       @NotNull BossRewardService rewards, @NotNull BossItems items) {
        super(registry);
        this.plugin = plugin;
        this.config = config;
        this.rewards = rewards;
        this.items = items;
    }

    @Override public @NotNull String id() { return TitanEvent.TYPE_ID; }
    @Override public @NotNull String name() { return "Titan"; }
    @Override public @NotNull String displayName() { return "Titan Boss"; }
    @Override public @NotNull Material icon() { return Material.IRON_BLOCK; }
    @Override public @NotNull BossSettings settings() { return config.get().titan; }
    @Override public @NotNull List<String> pointKinds() { return List.of("spawner", "fragment"); }
    @Override public @NotNull String minionDeathKey() { return "slave"; }

    @Override
    public @NotNull List<String> description() {
        return List.of("A titanium world boss.", "Top 3 damage dealers get Boss Keys.", "Setup: /boss");
    }

    @Override
    protected @NotNull BossFight createFight(@NotNull String spawnName, @NotNull Location spawn) {
        return new TitanEvent(plugin, config.get().titan, spawnName, spawn, rewards, this);
    }

    /** Fighter Slaves drop Titanium Scrap instead of iron and poppies. */
    @Override
    public @NotNull List<ItemStack> minionDrops() {
        int amount = config.get().titan.items.scrapDrop.roll();
        return amount > 0 ? List.of(items.create(BossItemType.TITANIUM_SCRAP).asQuantity(amount)) : List.of();
    }
}
