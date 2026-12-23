package net.playjfg.bosses.beastmaster;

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

/** The Beastmaster's switch in /minievent modules. */
public final class BeastmasterModule extends BossModule {

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRewardService rewards;
    private final BossItems items;

    public BeastmasterModule(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRegistry registry,
                             @NotNull BossRewardService rewards, @NotNull BossItems items) {
        super(registry);
        this.plugin = plugin;
        this.config = config;
        this.rewards = rewards;
        this.items = items;
    }

    @Override public @NotNull String id() { return BeastmasterEvent.TYPE_ID; }
    @Override public @NotNull String name() { return "Beastmaster"; }
    @Override public @NotNull String displayName() { return "Beastmaster Boss"; }
    @Override public @NotNull Material icon() { return Material.SADDLE; }
    @Override public @NotNull BossSettings settings() { return config.get().beastmaster; }
    @Override public @NotNull String minionDeathKey() { return "war-wolf"; }

    @Override
    public @NotNull List<String> description() {
        return List.of("A rider and his giant ravager: two bosses in one.", "Top 3 damage dealers get Boss Keys.", "Setup: /boss");
    }

    @Override
    protected @NotNull BossFight createFight(@NotNull String spawnName, @NotNull Location spawn) {
        return new BeastmasterEvent(plugin, config.get().beastmaster, spawnName, spawn, rewards, this);
    }

    @Override
    public @NotNull List<ItemStack> minionDrops() {
        int hides = config.get().beastmaster.items.hideDrop.roll();
        return hides > 0 ? List.of(items.create(BossItemType.THICK_HIDE).asQuantity(hides)) : List.of();
    }
}
