package net.playjfg.koth.item;

import net.playjfg.koth.config.KothConfig;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The 3x3 crafting table recipes for KoTH items, their recipe book unlocks,
 * and a guard so KoTH items can't be used up in vanilla recipes.
 */
public final class KothRecipes implements Listener {

    private final Plugin plugin;
    private final Supplier<KothConfig> config;
    private final KothItems items;

    /** Recipes currently on the server. Swapped as a whole on reload. */
    private volatile List<NamespacedKey> active = List.of();

    public KothRecipes(@NotNull Plugin plugin, @NotNull Supplier<KothConfig> config, @NotNull KothItems items) {
        this.plugin = plugin;
        this.config = config;
        this.items = items;
    }

    /** Removes the old recipes and adds the enabled ones again, so reload picks up new item looks. */
    public synchronized void register() {
        unregister();
        KothConfig.Recipes toggles = config.get().recipes;
        RecipeChoice shard = shardChoice(items.create(KothItemType.KOTH_SHARD));
        List<NamespacedKey> added = new ArrayList<>();

        if (toggles.hillflare) {
            added.add(add(KothItemType.HILLFLARE, shard, new String[]{"S", "F", "S"},
                    'F', Material.FIREWORK_ROCKET));
        }
        if (toggles.conquerorRation) {
            added.add(add(KothItemType.CONQUEROR_RATION, shard, new String[]{"SSS", " G "},
                    'G', Material.GOLDEN_APPLE));
        }
        if (toggles.kothSummoner) {
            added.add(add(KothItemType.KOTH_SUMMONER, shard, new String[]{"GSG", "SNS", "GSG"},
                    'G', Material.GOLD_BLOCK, 'N', Material.NETHER_STAR));
        }
        if (toggles.soulboundSigil) {
            added.add(add(KothItemType.SOULBOUND_SIGIL, shard, new String[]{"SAS", "SES", "SAS"},
                    'A', Material.AMETHYST_SHARD, 'E', Material.ECHO_SHARD));
        }
        if (toggles.kothAnchor) {
            added.add(add(KothItemType.KOTH_ANCHOR, shard, new String[]{"SSS", "SNS", "SSS"},
                    'N', Material.NETHERITE_INGOT));
        }
        active = List.copyOf(added);
    }

    public synchronized void unregister() {
        for (NamespacedKey key : active) Bukkit.removeRecipe(key);
        active = List.of();
    }

    /** The constructor is deprecated in 26.3, but RecipeChoice.exactChoice() doesn't exist on 26.2 servers. */
    @SuppressWarnings("removal")
    private static @NotNull RecipeChoice shardChoice(@NotNull ItemStack shard) {
        return new RecipeChoice.ExactChoice(shard);
    }

    /** 'S' is always the KoTH Shard. The rest are pairs of symbol and vanilla material. */
    private @NotNull NamespacedKey add(@NotNull KothItemType result, @NotNull RecipeChoice shard,
                                       @NotNull String[] shape, @NotNull Object... ingredients) {
        NamespacedKey key = new NamespacedKey(plugin, result.id());
        ShapedRecipe recipe = new ShapedRecipe(key, items.create(result));
        recipe.shape(shape);
        recipe.setIngredient('S', shard);
        for (int i = 0; i < ingredients.length; i += 2) {
            recipe.setIngredient((Character) ingredients[i], (Material) ingredients[i + 1]);
        }
        Bukkit.addRecipe(recipe);
        return key;
    }

    // ---- Recipe book ----

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onPickup(@NotNull EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && KothItems.is(event.getItem().getItemStack(), KothItemType.KOTH_SHARD)) {
            discover(player);
        }
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        discover(event.getPlayer());
    }

    private void discover(@NotNull Player player) {
        List<NamespacedKey> keys = active;
        if (!keys.isEmpty()) player.discoverRecipes(keys);
    }

    // ---- Craft guard ----

    /**
     * KoTH items share materials with vanilla items (an Echo Shard sigil would make a Recovery Compass).
     * Our recipes may only use KoTH Shards; every other recipe may use no KoTH item at all.
     */
    @EventHandler
    public void onPrepareCraft(@NotNull PrepareItemCraftEvent event) {
        Recipe recipe = event.getRecipe();
        if (recipe == null) return;
        boolean ours = recipe instanceof Keyed keyed && active.contains(keyed.getKey());

        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            KothItemType type = KothItems.typeOf(ingredient);
            if (type == null || (ours && type == KothItemType.KOTH_SHARD)) continue;
            event.getInventory().setResult(null);
            return;
        }
    }
}
