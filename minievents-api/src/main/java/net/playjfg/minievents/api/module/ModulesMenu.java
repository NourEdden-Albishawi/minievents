package net.playjfg.minievents.api.module;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Admin menu: one icon per event. Click it to turn it on or off. */
public final class ModulesMenu implements Listener {

    public static final String PERMISSION = "minievents.admin";

    private final Plugin plugin;
    private final ModuleManager modules;

    public ModulesMenu(@NotNull Plugin plugin, @NotNull ModuleManager modules) {
        this.plugin = plugin;
        this.modules = modules;
    }

    private static final class Holder implements InventoryHolder {
        final List<String> slots = new ArrayList<>();
        Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public void open(@NotNull Player player) {
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
            return;
        }
        var all = modules.all();
        int size = Math.max(27, Math.min(54, ((all.size() + 9) / 9 + 1) * 9));
        Holder holder = new Holder();
        Inventory inv = Bukkit.createInventory(holder, size,
                Component.text("Mini Events • Modules", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        holder.inventory = inv;
        int slot = 10;
        for (EventModule module : all) {
            if (slot % 9 == 8) slot += 2;
            if (slot >= size - 9) break;
            inv.setItem(slot, icon(module));
            while (holder.slots.size() < slot) holder.slots.add(null);
            holder.slots.add(module.id());
            slot++;
        }
        if (all.isEmpty()) inv.setItem(13, named(Material.BARRIER, Component.text("No modules installed", NamedTextColor.GRAY), List.of()));
        player.openInventory(inv);
    }

    private ItemStack icon(EventModule module) {
        boolean on = modules.isEnabled(module.id());
        List<Component> lore = new ArrayList<>();
        for (String line : module.description()) lore.add(Component.text(line, NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(on ? Component.text("● Enabled", NamedTextColor.GREEN) : Component.text("● Disabled", NamedTextColor.RED));
        String error = modules.lastError(module.id());
        if (!on && error != null) lore.add(Component.text("Last start failed: " + error, NamedTextColor.GOLD));
        lore.add(Component.text(on ? "Click to disable" : "Click to enable", NamedTextColor.YELLOW));
        ItemStack item = named(on ? module.icon() : Material.GRAY_DYE,
                Component.text(module.displayName(), on ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD), lore);
        if (on) item.editMeta(m -> m.setEnchantmentGlintOverride(true));
        return item;
    }

    private static ItemStack named(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(m -> {
            m.displayName(name.decoration(TextDecoration.ITALIC, false));
            m.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
        });
        return item;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!player.hasPermission(PERMISSION)) {
            player.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        String id = slot < holder.slots.size() ? holder.slots.get(slot) : null;
        if (id == null) return;
        boolean turnOn = !modules.isEnabled(id);
        // Turn it on/off on the server thread, then refresh the menu for the admin.
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            boolean ok = modules.set(id, turnOn);
            EventModule module = modules.get(id);
            String name = module == null ? id : module.displayName();
            player.getScheduler().run(plugin, t -> {
                if (!ok) player.sendMessage(Component.text(name + " could not start: " + modules.lastError(id), NamedTextColor.RED));
                else player.sendMessage(Component.text(name + (turnOn ? " enabled." : " disabled."), turnOn ? NamedTextColor.GREEN : NamedTextColor.RED));
                player.playSound(player.getLocation(), ok ? Sound.UI_BUTTON_CLICK : Sound.ENTITY_VILLAGER_NO, 0.6f, 1f);
                if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Holder) open(player);
            }, null);
        });
    }
}
