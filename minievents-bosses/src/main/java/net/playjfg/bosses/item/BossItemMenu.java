package net.playjfg.bosses.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.Menus;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** What /boss giveitem opens: every boss item, laid out as in config.yml. Clicking one gives it. Admins only. */
public final class BossItemMenu implements Listener {

    private static final String ADMIN = "bosses.admin";

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, BossItemType> shown = new HashMap<>();
        private Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final Supplier<BossesConfig> config;
    private final BossItems items;

    public BossItemMenu(@NotNull Supplier<BossesConfig> config, @NotNull BossItems items) {
        this.config = config;
        this.items = items;
    }

    /** Only on the player's own thread. */
    public void open(@NotNull Player player) {
        Menus.BossItems menu = config.get().menus.bossItems;
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, menu.size(), MessageService.parse(menu.title));
        MenuIcons.fill(holder.inventory, menu.filler);
        menu.slots.forEach((id, slot) -> {
            BossItemType type = BossItemType.fromId(id);
            if (type == null || slot == null || slot < 0 || slot >= menu.size() || holder.shown.putIfAbsent(slot, type) != null) return;
            holder.inventory.setItem(slot, icon(type, menu));
        });
        player.openInventory(holder.inventory);
    }

    private @NotNull ItemStack icon(@NotNull BossItemType type, @NotNull Menus.BossItems menu) {
        ItemStack icon = items.create(type);
        TagResolver tags = TagResolver.resolver(Placeholder.unparsed("id", type.id()),
                Placeholder.unparsed("stack", String.valueOf(icon.getMaxStackSize())));
        icon.editMeta(meta -> {
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.addAll(MenuIcons.lines(menu.lore, tags));
            if (icon.getMaxStackSize() > 1) lore.addAll(MenuIcons.lines(menu.stackLore, tags));
            lore.addAll(MenuIcons.lines(menu.lastLore, tags));
            meta.lore(lore);
        });
        return icon;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(@NotNull InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true); // the icons aren't the items
        if (!(event.getWhoClicked() instanceof Player player) || !player.hasPermission(ADMIN)) return;
        BossItemType type = holder.shown.get(event.getRawSlot());
        if (type == null) return;
        if (event.getClick() == ClickType.DOUBLE_CLICK || !event.isLeftClick() && !event.isRightClick()) return;

        ItemStack item = items.create(type);
        BossItems.giveNow(player, item, event.isShiftClick() ? item.getMaxStackSize() : 1);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.2f);
    }

    @EventHandler
    public void onDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }
}
