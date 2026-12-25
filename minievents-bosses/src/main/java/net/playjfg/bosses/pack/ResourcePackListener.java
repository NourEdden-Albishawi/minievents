package net.playjfg.bosses.pack;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The optional boss resource pack. Players choose it with /boss pack and get it on every join until they turn it off.
 * Nobody is ever forced: without it, everything keeps its vanilla look.
 */
public final class ResourcePackListener implements Listener {

    /** On the player: 1 = wants the pack, 0 = said no or turned it off. Missing = hasn't been asked yet. */
    private static final NamespacedKey CHOICE = new NamespacedKey("bosses", "resource_pack");
    /** Always the same, so a new version replaces the old one. */
    private static final UUID PACK_ID = UUID.fromString("6f1d2c0e-6a35-4b7e-9d0b-2f6b7c1e8a54");

    private final Plugin plugin;
    private final Supplier<BossesConfig> config;
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();

    public ResourcePackListener(@NotNull Plugin plugin, @NotNull Supplier<BossesConfig> config) {
        this.plugin = plugin;
        this.config = config;
    }

    /** True once this player's game has the pack ready. Any thread. */
    public boolean hasPack(@NotNull Player player) {
        return loaded.contains(player.getUniqueId());
    }

    /** The same, unless 3D models are turned off. */
    public boolean seesModels(@NotNull Player player) {
        return hasPack(player) && config.get().resourcePack.bossModels;
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        loaded.remove(event.getPlayer().getUniqueId());
    }

    /** /boss pack. Runs on the player's thread. */
    public void toggle(@NotNull Player player) {
        BossesConfig.ResourcePack settings = config.get().resourcePack;
        Byte choice = choice(player);
        if (choice != null && choice == 1) {
            choose(player, false);
            loaded.remove(player.getUniqueId());
            player.removeResourcePack(PACK_ID);
            MessageService.send(player, settings.disabledMessage);
        } else if (settings.url.isBlank()) {
            MessageService.send(player, settings.unavailableMessage);
        } else {
            choose(player, true);
            send(player, settings);
        }
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        BossesConfig.ResourcePack settings = config.get().resourcePack;
        if (settings.url.isBlank()) return;
        Player player = event.getPlayer();
        Byte choice = choice(player);
        if (choice == null) {
            if (settings.offerOnce.isBlank()) return;
            choose(player, false);
            MessageService.send(player, settings.offerOnce);
        } else if (choice == 1) {
            send(player, settings);
        }
    }

    @EventHandler
    public void onStatus(@NotNull PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID())) return;
        Player player = event.getPlayer();
        BossesConfig.ResourcePack settings = config.get().resourcePack;
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> loaded.add(player.getUniqueId());
            case DECLINED, DISCARDED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> loaded.remove(player.getUniqueId());
            default -> {
            }
        }
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> MessageService.send(player, settings.loadedMessage);
            case DECLINED -> {
                // This event may not be on the player's thread.
                player.getScheduler().run(plugin, t -> choose(player, false), null);
                MessageService.send(player, settings.declinedMessage);
            }
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> {
                plugin.getLogger().warning("The boss resource pack failed for " + player.getName() + ": " + event.getStatus());
                MessageService.send(player, settings.failedMessage);
            }
            default -> {
            }
        }
    }

    private void send(@NotNull Player player, @NotNull BossesConfig.ResourcePack settings) {
        player.addResourcePack(PACK_ID, settings.url.trim(), hash(settings.sha1), settings.prompt.isBlank() ? null : settings.prompt, false);
    }

    /** Without a hash the pack still works, but clients may keep an old version after you upload a new one. */
    private byte @Nullable [] hash(@NotNull String sha1) {
        String text = sha1.trim();
        if (text.isEmpty()) return null;
        try {
            byte[] bytes = HexFormat.of().parseHex(text);
            if (bytes.length == 20) return bytes;
        } catch (IllegalArgumentException ignored) {
            // reported below
        }
        plugin.getLogger().warning("resource-pack.sha1 in config.yml isn't a SHA-1 (40 letters and digits), so it's ignored.");
        return null;
    }

    private static @Nullable Byte choice(@NotNull Player player) {
        return player.getPersistentDataContainer().get(CHOICE, PersistentDataType.BYTE);
    }

    private static void choose(@NotNull Player player, boolean on) {
        player.getPersistentDataContainer().set(CHOICE, PersistentDataType.BYTE, (byte) (on ? 1 : 0));
    }
}
