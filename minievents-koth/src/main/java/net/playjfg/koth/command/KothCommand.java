package net.playjfg.koth.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.playjfg.koth.KothModule;
import net.playjfg.koth.KothPlugin;
import net.playjfg.koth.game.KothEvent;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /koth admin commands, built with Paper's own command system (no extra library).
 *
 *   /koth start | stop | pos1 | pos2 | setzone | reload
 */
public final class KothCommand {

    private static final String PERMISSION = "koth.admin";

    private final KothPlugin plugin;
    private final KothModule module;

    /** Corners picked with pos1/pos2, until /koth setzone saves them. Only admins use it, so it stays tiny. */
    private final Map<UUID, Location> pos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2 = new ConcurrentHashMap<>();

    public KothCommand(@NotNull KothPlugin plugin, @NotNull KothModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    public @NotNull LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("koth")
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .executes(this::help)
                .then(Commands.literal("start").executes(this::start))
                .then(Commands.literal("stop").executes(this::stop))
                .then(Commands.literal("pos1").executes(ctx -> setCorner(ctx, pos1, "1")))
                .then(Commands.literal("pos2").executes(ctx -> setCorner(ctx, pos2, "2")))
                .then(Commands.literal("setzone").executes(this::setZone))
                .then(Commands.literal("reload").executes(this::reload))
                .build();
    }

    private int help(CommandContext<CommandSourceStack> ctx) {
        reply(ctx, "<gold>KOTH <gray>» <yellow>/koth start, stop, pos1, pos2, setzone, reload");
        return Command.SINGLE_SUCCESS;
    }

    private int start(CommandContext<CommandSourceStack> ctx) {
        String message = switch (module.startNow()) {
            case STARTED -> "<green>KOTH started.";
            case MODULE_OFF -> "<red>KOTH is turned off. Turn it on in /minievent modules.";
            case ALREADY_RUNNING -> "<red>A KOTH game is already running.";
            case WORLD_MISSING -> "<red>The zone's world isn't loaded. Check zone.world in config.yml.";
        };
        reply(ctx, message);
        return Command.SINGLE_SUCCESS;
    }

    private int stop(CommandContext<CommandSourceStack> ctx) {
        int stopped = MiniEventsAPI.getManager().stopAllByType(KothEvent.TYPE_ID, EndReason.CANCELLED);
        reply(ctx, stopped > 0 ? "<yellow>KOTH stopped. No rewards were given." : "<red>No KOTH game is running.");
        return Command.SINGLE_SUCCESS;
    }

    /** Saves the block the admin is standing on as one corner. */
    private int setCorner(CommandContext<CommandSourceStack> ctx, Map<UUID, Location> corners, String number) {
        if (!(ctx.getSource().getSender() instanceof Player player)) {
            reply(ctx, "<red>Only players can do this.");
            return 0;
        }
        Location block = player.getLocation().toBlockLocation();
        corners.put(player.getUniqueId(), block);
        reply(ctx, "<green>Corner " + number + " set to <white>" + block.getBlockX() + ", " + block.getBlockY() + ", " + block.getBlockZ());
        return Command.SINGLE_SUCCESS;
    }

    /** Writes both corners to config.yml and reloads. */
    private int setZone(CommandContext<CommandSourceStack> ctx) {
        if (!(ctx.getSource().getSender() instanceof Player player)) {
            reply(ctx, "<red>Only players can do this.");
            return 0;
        }
        Location a = pos1.get(player.getUniqueId());
        Location b = pos2.get(player.getUniqueId());
        if (a == null || b == null) {
            reply(ctx, "<red>Set both corners first with /koth pos1 and /koth pos2.");
            return 0;
        }
        if (!a.getWorld().equals(b.getWorld())) {
            reply(ctx, "<red>Both corners must be in the same world.");
            return 0;
        }

        pos1.remove(player.getUniqueId());
        pos2.remove(player.getUniqueId());
        plugin.saveZone(a, b);
        reply(ctx, "<green>Zone saved. The next KOTH game will use it.");
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandContext<CommandSourceStack> ctx) {
        try {
            plugin.reloadKoth();
            reply(ctx, "<green>KOTH config reloaded.");
        } catch (RuntimeException ex) {
            // A broken config keeps the old settings, so nothing stops working.
            reply(ctx, "<red>Reload failed, kept the old settings: <white>" + ex.getMessage());
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void reply(CommandContext<CommandSourceStack> ctx, String miniMessage) {
        CommandSender sender = ctx.getSource().getSender();
        MessageService.send(sender, miniMessage);
    }
}
