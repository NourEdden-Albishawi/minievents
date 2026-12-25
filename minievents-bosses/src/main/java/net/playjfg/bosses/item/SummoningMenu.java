package net.playjfg.bosses.item;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.Menus;
import net.playjfg.bosses.config.Texts;
import net.playjfg.bosses.core.BossModule;
import net.playjfg.bosses.core.BossRegistry;
import net.playjfg.bosses.core.PlaceholderValues;
import net.playjfg.bosses.stats.BossStats;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The Summoning Eye: right-click opens a menu with every boss, and the chosen one rises at its arena. The eye is only
 * used up once a boss really starts. Everything here runs on the player's own thread.
 */
public final class SummoningMenu implements Listener {

    /** Says which boss a button is for. The resource pack shows that boss's face, without it the button has its normal icon. */
    private static final NamespacedKey FACE = new NamespacedKey("bosses", "menu_icon");

    private static final class Holder implements InventoryHolder {
        private final Menus.BossSummoning menu;
        private final Map<Integer, BossModule> shown = new HashMap<>();
        private Inventory inventory;

        private Holder(@NotNull Menus.BossSummoning menu) {
            this.menu = menu;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossRegistry bosses;
    private final BossStats stats;

    public SummoningMenu(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossRegistry bosses, @NotNull BossStats stats) {
        this.plugin = plugin;
        this.config = config;
        this.bosses = bosses;
        this.stats = stats;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(@NotNull PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK || !BossItems.is(event.getItem(), BossItemType.SUMMONING_EYE)) return;
        event.setCancelled(true);
        // Bukkit says not to open inventories inside this event.
        Player player = event.getPlayer();
        player.getScheduler().run(plugin, task -> open(player), null);
    }

    void open(@NotNull Player player) {
        Menus.BossSummoning menu = config.get().menus.bossSummoning;
        Holder holder = new Holder(menu);
        holder.inventory = Bukkit.createInventory(holder, menu.size(), MessageService.parse(menu.title));
        MenuIcons.fill(holder.inventory, menu.filler);
        Map<String, Menus.Button> defaults = Menus.BossSummoning.defaultBosses();
        for (BossModule boss : bosses.all()) {
            int slot = button(menu, defaults, boss).slot;
            if (slot >= 0 && slot < menu.size()) holder.shown.putIfAbsent(slot, boss);
        }
        draw(player, holder);
        player.openInventory(holder.inventory);
        // Someone else could awaken a boss while it's open.
        player.getScheduler().runAtFixedRate(plugin, task -> {
            if (player.getOpenInventory().getTopInventory().getHolder(false) != holder) task.cancel();
            else draw(player, holder);
        }, null, 20L, 20L);
    }

    private static @NotNull Menus.Button button(@NotNull Menus.BossSummoning menu, @NotNull Map<String, Menus.Button> defaults, @NotNull BossModule boss) {
        Menus.Button button = menu.bosses.get(boss.id());
        if (button == null) button = defaults.get(boss.id());
        return button == null ? new Menus.Button() : button;
    }

    private void draw(@NotNull Player player, @NotNull Holder holder) {
        Texts.Summoning texts = config.get().summoning;
        Map<String, Menus.Button> defaults = Menus.BossSummoning.defaultBosses();
        boolean running = bosses.activeFight() != null;
        holder.shown.forEach((slot, boss) -> {
            String arena = arena(boss, player.getLocation());
            boolean possible = boss.isEnabled() && boss.hasSpawns();
            String status = !possible ? texts.statusUnavailable : running ? texts.statusRunning : texts.statusReady;
            ItemStack icon = MenuIcons.icon(button(holder.menu, defaults, boss), TagResolver.resolver(
                    Placeholder.parsed("boss", boss.settings().boss().name),
                    Placeholder.unparsed("health", String.valueOf((long) boss.maxHealth())),
                    Placeholder.unparsed("arena", arena == null ? texts.noArena : arena),
                    Placeholder.unparsed("next", PlaceholderValues.untilNext(boss, config.get().placeholders)),
                    Placeholder.parsed("status", status)));
            icon.editMeta(meta -> meta.getPersistentDataContainer().set(FACE, PersistentDataType.STRING, boss.id()));
            holder.inventory.setItem(slot, icon);
        });
    }

    /** The boss's closest arena in this world. If it has none here, its first one anywhere. */
    private static @Nullable String arena(@NotNull BossModule boss, @NotNull Location at) {
        Map<String, BossesConfig.SpawnPoint> spawns = boss.settings().spawns();
        if (spawns == null || spawns.isEmpty()) return null;
        String best = null;
        double closest = Double.MAX_VALUE;
        for (Map.Entry<String, BossesConfig.SpawnPoint> entry : spawns.entrySet()) {
            double distance = distanceSquared(entry.getValue(), at);
            if (best == null || distance < closest) {
                best = entry.getKey();
                closest = distance;
            }
        }
        return best;
    }

    private static double distanceSquared(@NotNull BossesConfig.SpawnPoint point, @NotNull Location at) {
        if (!at.getWorld().getName().equals(point.world)) return Double.MAX_VALUE;
        double dx = at.getX() - point.x, dy = at.getY() - point.y, dz = at.getZ() - point.z;
        return dx * dx + dy * dy + dz * dz;
    }

    // ---- Clicks ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(@NotNull InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClick() == ClickType.DOUBLE_CLICK
                || !event.isLeftClick() && !event.isRightClick()) return;
        BossModule boss = holder.shown.get(event.getRawSlot());
        if (boss == null) return;
        if (summon(player, boss)) {
            player.getScheduler().run(plugin, task -> {
                if (player.getOpenInventory().getTopInventory().getHolder(false) == holder) player.closeInventory();
            }, null);
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            draw(player, holder);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }

    /** @return true if the boss is rising now, and one eye is gone for it */
    private boolean summon(@NotNull Player player, @NotNull BossModule boss) {
        Texts.Summoning texts = config.get().summoning;
        TagResolver name = Placeholder.parsed("boss", boss.settings().boss().name);
        int slot = eyeSlot(player);
        if (slot < 0) {
            MessageService.send(player, texts.noEye, name);
            return false;
        }
        String arena = arena(boss, player.getLocation());
        double most = config.get().customItems.general.summoning.maxDistance;
        if (arena != null && most > 0 && distanceSquared(boss.settings().spawns().get(arena), player.getLocation()) > most * most) {
            MessageService.send(player, texts.tooFar, name, Placeholder.unparsed("distance", String.valueOf((long) most)));
            return false;
        }
        switch (arena == null ? BossModule.StartResult.NO_SPAWNS : boss.startNow(arena)) {
            case STARTED -> {
                PlayerInventory inventory = player.getInventory();
                ItemStack eye = inventory.getItem(slot);
                inventory.setItem(slot, eye.getAmount() > 1 ? eye.asQuantity(eye.getAmount() - 1) : null);
                stats.summoned(player, boss.id());
                MessageService.broadcast(texts.summoned, name, Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("spawn", arena));
                return true;
            }
            case ALREADY_RUNNING -> MessageService.send(player, texts.alreadyRunning, name);
            default -> MessageService.send(player, texts.unavailable, name);
        }
        return false;
    }

    /** The eye in a hand if there is one, else any in the inventory. -1 if there's none anymore. */
    private static int eyeSlot(@NotNull Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot : new int[]{inventory.getHeldItemSlot(), 40}) { // 40 = offhand
            if (BossItems.is(inventory.getItem(slot), BossItemType.SUMMONING_EYE)) return slot;
        }
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (BossItems.is(inventory.getItem(slot), BossItemType.SUMMONING_EYE)) return slot;
        }
        return -1;
    }
}
