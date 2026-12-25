package net.playjfg.bosses.item;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.CustomItems;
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
import java.util.Set;
import java.util.function.Supplier;

/**
 * Crafting recipes. 'S' is the boss's common drop (Titanium Scrap, Frost Shard, Blood Shard, Thick Hide) and 'H' its
 * rare one (Titan's Heart, Frozen Core, Bloodstone, Beast Heart).
 * Also a guard so boss items can't be used up in vanilla recipes (scrap is an iron nugget underneath).
 */
public final class BossRecipes implements Listener {

    /** The only boss items our own recipes may take. */
    private static final Set<BossItemType> INGREDIENTS = Set.of(BossItemType.TITANIUM_SCRAP, BossItemType.TITANS_HEART,
            BossItemType.FROST_SHARD, BossItemType.FROZEN_CORE, BossItemType.BLOOD_SHARD, BossItemType.BLOODSTONE,
            BossItemType.THICK_HIDE, BossItemType.BEAST_HEART);

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossItems items;
    private volatile List<NamespacedKey> active = List.of();

    public BossRecipes(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossItems items) {
        this.plugin = plugin;
        this.config = config;
        this.items = items;
    }

    /** Removes the old recipes and adds the enabled ones again. Called on enable and on /boss reload. */
    public synchronized void register() {
        unregister();
        List<NamespacedKey> added = new ArrayList<>(generalRecipes());
        added.addAll(titanRecipes());
        added.addAll(wardenRecipes());
        added.addAll(reaverRecipes());
        added.addAll(beastmasterRecipes());
        active = List.copyOf(added);
    }

    /** Items that belong to no boss. */
    private @NotNull List<NamespacedKey> generalRecipes() {
        CustomItems.Recipes toggles = config.get().customItems.general.recipes;
        if (!toggles.enabled) return List.of();
        RecipeChoice scrap = exact(items.create(BossItemType.TITANIUM_SCRAP));
        RecipeChoice heart = exact(items.create(BossItemType.TITANS_HEART));
        List<NamespacedKey> added = new ArrayList<>();
        if (toggles.shardsReactor) {
            added.add(add(BossItemType.TITAN_STAND, scrap, heart, "SSS", " H ", "S S"));
        }
        if (toggles.summoningEye) {
            // Something of every boss: a minion drop in each corner and a heart on each side.
            added.add(add(BossItemType.SUMMONING_EYE, scrap, heart, "SHA", "BNC", "DEF", 'N', Material.NETHER_STAR,
                    'A', exact(items.create(BossItemType.FROST_SHARD)), 'B', exact(items.create(BossItemType.FROZEN_CORE)),
                    'C', exact(items.create(BossItemType.BLOODSTONE)), 'D', exact(items.create(BossItemType.BLOOD_SHARD)),
                    'E', exact(items.create(BossItemType.BEAST_HEART)), 'F', exact(items.create(BossItemType.THICK_HIDE))));
        }
        return added;
    }

    private @NotNull List<NamespacedKey> titanRecipes() {
        BossesConfig.Recipes toggles = config.get().titan.items.recipes;
        if (!toggles.enabled) return List.of();
        RecipeChoice scrap = exact(items.create(BossItemType.TITANIUM_SCRAP));
        RecipeChoice heart = exact(items.create(BossItemType.TITANS_HEART));
        List<NamespacedKey> added = new ArrayList<>();

        if (toggles.titaniumPlating) {
            added.add(add(BossItemType.TITANIUM_PLATING, scrap, heart, "SSS", "SIS", "SSS", 'I', Material.IRON_BLOCK));
        }
        if (toggles.titanChestplate) {
            added.add(add(BossItemType.TITAN_CHESTPLATE, scrap, heart, "SHS", "SSS", "SSS"));
        }
        if (toggles.titaniumBannerHat) {
            added.add(add(BossItemType.TITANIUM_BANNER_HAT, scrap, heart, "SSS", "SBS", 'B', Material.WHITE_BANNER));
        }
        return added;
    }

    private @NotNull List<NamespacedKey> wardenRecipes() {
        BossesConfig.WardenRecipes toggles = config.get().frostWarden.items.recipes;
        if (!toggles.enabled) return List.of();
        RecipeChoice shard = exact(items.create(BossItemType.FROST_SHARD));
        RecipeChoice core = exact(items.create(BossItemType.FROZEN_CORE));
        List<NamespacedKey> added = new ArrayList<>();
        if (toggles.frostLantern) {
            added.add(add(BossItemType.FROST_LANTERN, shard, core, "SSS", "SLS", "SSS", 'L', Material.SOUL_LANTERN));
        }
        if (toggles.wardenHelmet) {
            added.add(add(BossItemType.TITAN_HELMET, shard, core, "SSS", "SHS"));
        }
        return added;
    }

    private @NotNull List<NamespacedKey> reaverRecipes() {
        BossesConfig.ReaverRecipes toggles = config.get().bloodReaver.items.recipes;
        if (!toggles.enabled) return List.of();
        RecipeChoice shard = exact(items.create(BossItemType.BLOOD_SHARD));
        RecipeChoice bloodstone = exact(items.create(BossItemType.BLOODSTONE));
        List<NamespacedKey> added = new ArrayList<>();
        if (toggles.reaversWhetstone) {
            added.add(add(BossItemType.REAVERS_WHETSTONE, shard, bloodstone, "SSS", "SHS", "SSS"));
        }
        if (toggles.reaverLeggings) {
            added.add(add(BossItemType.TITAN_LEGGINGS, shard, bloodstone, "SSS", "SHS", "S S"));
        }
        return added;
    }

    private @NotNull List<NamespacedKey> beastmasterRecipes() {
        BossesConfig.BeastmasterRecipes toggles = config.get().beastmaster.items.recipes;
        if (!toggles.enabled) return List.of();
        RecipeChoice hide = exact(items.create(BossItemType.THICK_HIDE));
        RecipeChoice heart = exact(items.create(BossItemType.BEAST_HEART));
        List<NamespacedKey> added = new ArrayList<>();
        if (toggles.huntersCharm) {
            added.add(add(BossItemType.HUNTERS_CHARM, hide, heart, "SSS", "SHS", "SSS"));
        }
        if (toggles.beastWhistle) {
            added.add(add(BossItemType.BEAST_WHISTLE, hide, heart, "SHS", "SGS", "SSS", 'G', Material.GOAT_HORN));
        }
        if (toggles.beastmasterBoots) {
            added.add(add(BossItemType.TITAN_BOOTS, hide, heart, "S S", "SHS"));
        }
        return added;
    }

    public synchronized void unregister() {
        for (NamespacedKey key : active) Bukkit.removeRecipe(key);
        active = List.of();
    }

    /** The constructor is deprecated in 26.3, but RecipeChoice.exactChoice() doesn't exist on 26.2 servers. */
    @SuppressWarnings("removal")
    private static @NotNull RecipeChoice exact(@NotNull ItemStack stack) {
        return new RecipeChoice.ExactChoice(stack);
    }

    /** Shape rows first, then pairs of symbol and vanilla material or item. S and H are set when used. */
    private @NotNull NamespacedKey add(@NotNull BossItemType result, @NotNull RecipeChoice scrap,
                                       @NotNull RecipeChoice heart, @NotNull Object... shapeAndIngredients) {
        List<String> rows = new ArrayList<>();
        int i = 0;
        while (i < shapeAndIngredients.length && shapeAndIngredients[i] instanceof String row) {
            rows.add(row);
            i++;
        }
        NamespacedKey key = new NamespacedKey(plugin, result.id());
        ShapedRecipe recipe = new ShapedRecipe(key, items.create(result));
        recipe.shape(rows.toArray(String[]::new));
        String shape = String.join("", rows);
        if (shape.indexOf('S') >= 0) recipe.setIngredient('S', scrap);
        if (shape.indexOf('H') >= 0) recipe.setIngredient('H', heart);
        for (; i + 1 < shapeAndIngredients.length; i += 2) {
            char symbol = (Character) shapeAndIngredients[i];
            if (shapeAndIngredients[i + 1] instanceof RecipeChoice choice) recipe.setIngredient(symbol, choice);
            else recipe.setIngredient(symbol, (Material) shapeAndIngredients[i + 1]);
        }
        Bukkit.addRecipe(recipe);
        return key;
    }

    // ---- Recipe book ----

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onPickup(@NotNull EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        // Set.of(...).contains(null) throws, and most pickups are plain items with no boss id.
        BossItemType type = BossItems.typeOf(event.getItem().getItemStack());
        if (type != null && INGREDIENTS.contains(type)) {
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

    @EventHandler
    public void onPrepareCraft(@NotNull PrepareItemCraftEvent event) {
        Recipe recipe = event.getRecipe();
        if (recipe == null) return;
        boolean ours = recipe instanceof Keyed keyed && active.contains(keyed.getKey());
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            BossItemType type = BossItems.typeOf(ingredient);
            if (type == null || (ours && INGREDIENTS.contains(type))) continue;
            event.getInventory().setResult(null);
            return;
        }
    }
}
