package net.playjfg.koth.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.playjfg.koth.KothModule;
import net.playjfg.koth.KothPlugin;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.koth.game.KothEvent;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.message.MessageService;
import net.playjfg.minievents.libs.cloud.annotations.Argument;
import net.playjfg.minievents.libs.cloud.annotations.Command;
import net.playjfg.minievents.libs.cloud.annotations.Permission;
import net.playjfg.minievents.libs.cloud.annotations.suggestion.Suggestions;
import net.playjfg.minievents.libs.cloud.context.CommandContext;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /koth admin commands, registered through MiniEventsAPI's Cloud AnnotationParser.
 *
 *   /koth start [arena] | stop | pos1 | pos2 | setzone <arena> | arenas | reload
 */
@Permission("koth.admin")
public final class KothCommand {

    private final KothPlugin plugin;
    private final KothModule module;

    /** Corners picked with pos1/pos2, until /koth setzone <arena> saves them. */
    private final Map<UUID, Location> pos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2 = new ConcurrentHashMap<>();

    public KothCommand(@NotNull KothPlugin plugin, @NotNull KothModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    @Suggestions("arenas")
    public @NotNull List<String> suggestArenas(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        Map<String, KothConfig.Arena> arenas = plugin.settings().arenas;
        if (arenas == null) return List.of();
        String lower = input.toLowerCase();
        return arenas.keySet().stream()
                .filter(id -> id.toLowerCase().startsWith(lower))
                .toList();
    }

    @Command("koth")
    public void help(@NotNull CommandSourceStack source) {
        reply(source, "<gold>KOTH <gray>» <yellow>/koth start [arena], stop, pos1, pos2, setzone <arena>, arenas, reload");
    }

    @Command("koth start [arena]")
    public void start(
            @NotNull CommandSourceStack source,
            @Nullable @Argument(value = "arena", suggestions = "arenas") String arenaId
    ) {
        String message = switch (module.startNow(arenaId)) {
            case STARTED -> arenaId == null
                    ? "<green>KOTH started (random arena)."
                    : "<green>KOTH started at arena <white>" + arenaId + "<green>.";
            case MODULE_OFF -> "<red>KOTH is turned off. Turn it on in /minievent modules.";
            case ALREADY_RUNNING -> "<red>A KOTH game is already running.";
            case NO_ARENAS -> "<red>No arenas are configured in config.yml.";
            case ARENA_NOT_FOUND -> "<red>Unknown arena <white>" + arenaId + "<red>. Check /koth arenas.";
            case WORLD_MISSING -> "<red>The arena's world isn't loaded. Check config.yml.";
        };
        reply(source, message);
    }

    @Command("koth stop")
    public void stop(@NotNull CommandSourceStack source) {
        int stopped = MiniEventsAPI.getManager().stopAllByType(KothEvent.TYPE_ID, EndReason.CANCELLED);
        reply(source, stopped > 0 ? "<yellow>KOTH stopped. No rewards were given." : "<red>No KOTH game is running.");
    }

    @Command("koth pos1")
    public void setPos1(@NotNull CommandSourceStack source) {
        setCorner(source, pos1, "1");
    }

    @Command("koth pos2")
    public void setPos2(@NotNull CommandSourceStack source) {
        setCorner(source, pos2, "2");
    }

    private void setCorner(@NotNull CommandSourceStack source, @NotNull Map<UUID, Location> corners, @NotNull String number) {
        if (!(source.getSender() instanceof Player player)) {
            reply(source, "<red>Only players can do this.");
            return;
        }
        Location block = player.getLocation().toBlockLocation();
        corners.put(player.getUniqueId(), block);
        reply(source, "<green>Corner " + number + " set to <white>" + block.getBlockX() + ", " + block.getBlockY() + ", " + block.getBlockZ());
    }

    @Command("koth setzone <arena>")
    public void setZone(
            @NotNull CommandSourceStack source,
            @NotNull @Argument(value = "arena", suggestions = "arenas") String arenaId
    ) {
        if (!(source.getSender() instanceof Player player)) {
            reply(source, "<red>Only players can do this.");
            return;
        }
        Location a = pos1.get(player.getUniqueId());
        Location b = pos2.get(player.getUniqueId());
        if (a == null || b == null) {
            reply(source, "<red>Set both corners first with /koth pos1 and /koth pos2.");
            return;
        }
        if (!a.getWorld().equals(b.getWorld())) {
            reply(source, "<red>Both corners must be in the same world.");
            return;
        }

        pos1.remove(player.getUniqueId());
        pos2.remove(player.getUniqueId());
        plugin.saveZone(arenaId, a, b);
        reply(source, "<green>Arena <white>" + arenaId.toLowerCase() + " <green>saved. The next KOTH game using it will load these bounds.");
    }

    @Command("koth arenas")
    public void listArenas(@NotNull CommandSourceStack source) {
        Map<String, KothConfig.Arena> arenas = plugin.settings().arenas;
        if (arenas == null || arenas.isEmpty()) {
            reply(source, "<red>No KoTH arenas are configured.");
            return;
        }

        reply(source, "<gold>Configured KoTH Arenas (<white>" + arenas.size() + "<gold>):");
        for (var entry : arenas.entrySet()) {
            KothConfig.Arena arena = entry.getValue();
            reply(source, " <gray>- <yellow>" + entry.getKey()
                    + " <gray>(" + arena.name + "<gray>) in <white>" + arena.world
                    + " <gray>[" + arena.pos1 + " -> " + arena.pos2 + "]");
        }
    }

    @Command("koth reload")
    public void reload(@NotNull CommandSourceStack source) {
        try {
            plugin.reloadKoth();
            reply(source, "<green>KOTH config reloaded.");
        } catch (Exception ex) {
            reply(source, "<red>Reload failed, kept the old settings: <white>" + ex.getMessage());
        }
    }

    private static void reply(@NotNull CommandSourceStack source, @NotNull String miniMessage) {
        CommandSender sender = source.getSender();
        MessageService.send(sender, miniMessage);
    }
}
