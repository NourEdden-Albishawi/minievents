package net.playjfg.koth.item;

import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.koth.KothModule;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The 27-slot arena picker a KoTH Summoner opens. The Summoner is only used up if the game really starts.
 */
public final class KothSummonerMenu implements Listener {

    private static final int SIZE = 27;

    private final Plugin plugin;
    private final Supplier<KothConfig> config;
    private final KothModule module;

    public KothSummonerMenu(@NotNull Plugin plugin, @NotNull Supplier<KothConfig> config, @NotNull KothModule module) {
        this.plugin = plugin;
        this.config = config;
        this.module = module;
    }

    /** Remembers which hand holds the Summoner and which arena each slot starts. */
    private static final class Holder implements InventoryHolder {
        private final EquipmentSlot hand;
        private final Map<Integer, String> arenaBySlot = new HashMap<>();
        private Inventory inventory;

        private Holder(@NotNull EquipmentSlot hand) {
            this.hand = hand;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public void open(@NotNull Player player, @NotNull EquipmentSlot hand) {
        KothConfig settings = config.get();
        Map<String, KothConfig.Arena> arenas = settings.arenas;
        if (arenas == null || arenas.isEmpty()) {
            MessageService.send(player, settings.itemMessages.summonNoArenas);
            return;
        }

        Holder holder = new Holder(hand);
        holder.inventory = Bukkit.createInventory(holder, SIZE, MessageService.parse(settings.itemOptions.summonerMenuTitle));

        ItemStack filler = icon(Material.GRAY_STAINED_GLASS_PANE, "<gray> ", List.of());
        for (int slot = 0; slot < SIZE; slot++) holder.inventory.setItem(slot, filler);

        Material iconMaterial = Material.matchMaterial(settings.itemOptions.summonerMenuIcon);
        if (iconMaterial == null || !iconMaterial.isItem()) iconMaterial = Material.BEACON;

        int slot = 0;
        for (var entry : arenas.entrySet()) {
            if (slot >= SIZE) break;
            holder.inventory.setItem(slot, icon(iconMaterial, entry.getValue().name, List.of("<yellow>Click to summon KoTH here.")));
            holder.arenaBySlot.put(slot, entry.getKey());
            slot++;
        }
        player.openInventory(holder.inventory);
    }

    private static @NotNull ItemStack icon(@NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(MessageService.parse(name).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            meta.lore(lore.stream()
                    .map(line -> MessageService.parse(line).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE))
                    .toList());
        });
        return stack;
    }

    // ---- Clicks ----

    @EventHandler
    public void onClick(@NotNull InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getRawSlot() >= SIZE) return;

        String arenaId = holder.arenaBySlot.get(event.getRawSlot());
        if (arenaId == null) return;
        // Bukkit says not to close inventories inside a click event, so wait a tick.
        player.getScheduler().run(plugin, task -> {
            player.closeInventory();
            summon(player, holder.hand, arenaId);
        }, null);
    }

    @EventHandler
    public void onDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }

    private void summon(@NotNull Player player, @NotNull EquipmentSlot hand, @NotNull String arenaId) {
        // Check again: the Summoner must still be in that hand when the game starts.
        ItemStack held = player.getInventory().getItem(hand);
        if (!KothItems.is(held, KothItemType.KOTH_SUMMONER)) return;

        KothConfig settings = config.get();
        KothConfig.ItemMessages messages = settings.itemMessages;
        switch (module.startNow(arenaId)) {
            case STARTED -> {
                held.setAmount(held.getAmount() - 1);
                player.getInventory().setItem(hand, held.getAmount() > 0 ? held : null);
                KothConfig.Arena arena = settings.arenas.get(arenaId);
                MessageService.broadcast(messages.summoned, TagResolver.resolver(
                        Placeholder.unparsed("player", player.getName()),
                        Placeholder.parsed("hill", arena != null ? arena.name : arenaId)));
                player.playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 1f);
            }
            case ALREADY_RUNNING -> MessageService.send(player, messages.summonAlreadyRunning);
            case MODULE_OFF -> MessageService.send(player, messages.summonModuleOff);
            case NO_ARENAS -> MessageService.send(player, messages.summonNoArenas);
            case ARENA_NOT_FOUND, WORLD_MISSING -> MessageService.send(player, messages.summonFailed);
        }
    }
}
