package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.Menus;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The Shards Reactor's menu: collect, one place per armor piece, and pick it up. The armor stays on the armor stand and
 * the menu only shows pictures of it. Every click first looks at the stand itself, on its own thread, so nothing can be
 * taken twice, even with the owner and an admin in the menu at the same time.
 */
final class ReactorMenu implements Listener {

    private static final double REACH = 8;

    private static final class Holder implements InventoryHolder {
        private final ArmorStand stand;
        /** The settings it was opened with, so a reload can't move the buttons under someone's mouse. */
        private final Menus.Reactor menu;
        private final Map<Integer, BossItemType> places;
        private Inventory inventory;

        private Holder(@NotNull ArmorStand stand, @NotNull Menus.Reactor menu) {
            this.stand = stand;
            this.menu = menu;
            this.places = places(menu);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final BossItems items;
    private final ShardsReactorListener reactors;

    ReactorMenu(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config, @NotNull BossItems items,
                @NotNull ShardsReactorListener reactors) {
        this.plugin = plugin;
        this.config = config;
        this.items = items;
        this.reactors = reactors;
    }

    /** Where each piece goes. A slot that's off the menu or used twice is left out. */
    private static @NotNull Map<Integer, BossItemType> places(@NotNull Menus.Reactor menu) {
        Map<Integer, BossItemType> places = new HashMap<>();
        places.put(menu.armorSlots.helmet, BossItemType.TITAN_HELMET);
        places.putIfAbsent(menu.armorSlots.chestplate, BossItemType.TITAN_CHESTPLATE);
        places.putIfAbsent(menu.armorSlots.leggings, BossItemType.TITAN_LEGGINGS);
        places.putIfAbsent(menu.armorSlots.boots, BossItemType.TITAN_BOOTS);
        places.keySet().removeIf(slot -> slot < 0 || slot >= menu.size());
        return places;
    }

    static @NotNull EquipmentSlot slot(@NotNull BossItemType piece) {
        return switch (piece) {
            case TITAN_HELMET -> EquipmentSlot.HEAD;
            case TITAN_CHESTPLATE -> EquipmentSlot.CHEST;
            case TITAN_LEGGINGS -> EquipmentSlot.LEGS;
            case TITAN_BOOTS -> EquipmentSlot.FEET;
            default -> throw new IllegalArgumentException(piece.id());
        };
    }

    void open(@NotNull Player player, @NotNull ArmorStand stand) {
        Menus.Reactor menu = config.get().menus.shardsReactor;
        Holder holder = new Holder(stand, menu);
        holder.inventory = Bukkit.createInventory(holder, menu.size(), MessageService.parse(menu.title, reactors.tags(stand)));
        MenuIcons.fill(holder.inventory, menu.filler);
        draw(holder);
        player.openInventory(holder.inventory);
        // Shards keep coming while it's open, and someone could break the reactor.
        player.getScheduler().runAtFixedRate(plugin, task -> {
            if (player.getOpenInventory().getTopInventory().getHolder(false) != holder) task.cancel();
            else if (usable(player, stand)) draw(holder);
            else {
                task.cancel();
                player.closeInventory();
            }
        }, null, 20L, 20L);
    }


    /** Close enough, still there, and safe to touch from this thread. */
    private boolean usable(@NotNull Player player, @NotNull ArmorStand stand) {
        if (!Bukkit.isOwnedByCurrentRegion(stand) || !stand.isValid() || !ShardsReactorListener.canUse(player, stand)) return false;
        Location at = stand.getLocation(), from = player.getLocation();
        return at.getWorld().equals(from.getWorld()) && at.distanceSquared(from) <= REACH * REACH;
    }

    // ---- Looks ----

    private void draw(@NotNull Holder holder) {
        Menus.Reactor menu = holder.menu;
        TagResolver tags = reactors.tags(holder.stand);
        MenuIcons.put(holder.inventory, menu.collect.slot, MenuIcons.icon(menu.collect, tags));
        MenuIcons.put(holder.inventory, menu.pickUp.slot, MenuIcons.icon(menu.pickUp, tags));
        holder.places.forEach((slot, piece) -> holder.inventory.setItem(slot, place(holder.stand, piece, menu, tags)));
    }

    private @NotNull ItemStack place(@NotNull ArmorStand stand, @NotNull BossItemType piece, @NotNull Menus.Reactor menu,
                                     @NotNull TagResolver tags) {
        ItemStack worn = stand.getEquipment().getItem(slot(piece));
        if (!worn.isEmpty()) {
            ItemStack picture = worn.clone();
            picture.editMeta(meta -> {
                List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                lore.addAll(MenuIcons.lines(menu.filledLore, tags));
                meta.lore(lore);
            });
            return picture;
        }
        BossesConfig all = config.get();
        String boss = switch (piece) {
            case TITAN_HELMET -> all.frostWarden.boss.name;
            case TITAN_LEGGINGS -> all.bloodReaver.boss.name;
            case TITAN_BOOTS -> all.beastmaster.boss.name;
            default -> all.titan.boss.name;
        };
        return MenuIcons.icon(menu.empty, TagResolver.resolver(tags,
                Placeholder.component("item", items.name(piece)),
                Placeholder.component("boss", MessageService.parse(boss)),
                Placeholder.unparsed("bonus", String.valueOf(piece.generatorRate(all.reactor)))));
    }

    // ---- Clicks ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(@NotNull InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        boolean inMenu = event.getRawSlot() < holder.menu.size();
        boolean shift = event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY;
        // In their own inventory players can do what they like, as long as nothing moves into or out of the menu.
        if (!inMenu && !shift && event.getAction() != InventoryAction.COLLECT_TO_CURSOR) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0) return;
        ArmorStand stand = holder.stand;
        if (!usable(player, stand)) {
            close(player);
            return;
        }

        if (!inMenu) {
            if (shift) insert(event, stand);
        } else if (holder.places.containsKey(event.getRawSlot())) {
            click(event, player, stand, holder.places.get(event.getRawSlot()));
        } else if (event.getClick() == ClickType.DOUBLE_CLICK) {
            return; // comes after two normal clicks
        } else if (event.getRawSlot() == holder.menu.collect.slot) {
            reactors.collect(player, stand);
        } else if (event.getRawSlot() == holder.menu.pickUp.slot) {
            reactors.pickUp(player, stand);
            close(player);
            return;
        }
        reactors.refreshName(stand);
        draw(holder);
    }

    /** Shift-click on a piece in the player's inventory. */
    private void insert(@NotNull InventoryClickEvent event, @NotNull ArmorStand stand) {
        ItemStack clicked = event.getCurrentItem();
        BossItemType piece = BossItems.typeOf(clicked);
        if (piece == null || !piece.isArmor() || !stand.getEquipment().getItem(slot(piece)).isEmpty()) return;
        put(stand, piece, clicked.asOne());
        event.setCurrentItem(clicked.getAmount() > 1 ? clicked.asQuantity(clicked.getAmount() - 1) : null);
    }

    private void click(@NotNull InventoryClickEvent event, @NotNull Player player, @NotNull ArmorStand stand, @NotNull BossItemType piece) {
        // Number keys and dropping do nothing, and a double click comes after two normal ones.
        if (event.getClick() == ClickType.DOUBLE_CLICK || !event.isLeftClick() && !event.isRightClick()) return;
        ItemStack worn = stand.getEquipment().getItem(slot(piece)).clone();
        ItemStack held = event.getView().getCursor();
        if (held.isEmpty()) {
            if (worn.isEmpty()) return;
            if (event.isShiftClick() && player.getInventory().firstEmpty() < 0) return;
            stand.getEquipment().setItem(slot(piece), null);
            if (event.isShiftClick()) BossItems.giveNow(player, worn, worn.getAmount());
            else event.getView().setCursor(worn);
        } else if (!BossItems.is(held, piece)) {
            MessageService.send(player, config.get().reactor.wrongItem, Placeholder.component("item", items.name(piece)));
            return;
        } else {
            if (held.getAmount() > 1 && !worn.isEmpty()) return; // no room in the hand for the old one
            ItemStack rest = held.getAmount() > 1 ? held.asQuantity(held.getAmount() - 1) : worn;
            put(stand, piece, held.asOne());
            event.getView().setCursor(rest.isEmpty() ? null : rest);
        }
        player.playSound(stand.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 1f);
    }

    private void put(@NotNull ArmorStand stand, @NotNull BossItemType piece, @NotNull ItemStack item) {
        items.refresh(item);
        stand.getEquipment().setItem(slot(piece), item);
    }

    /** Bukkit says not to close inventories inside a click event, so a tick later. */
    private void close(@NotNull Player player) {
        player.getScheduler().run(plugin, task -> {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Holder) player.closeInventory();
        }, null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(@NotNull InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        for (int slot : event.getRawSlots()) {
            if (slot < holder.menu.size()) event.setCancelled(true);
        }
    }
}
