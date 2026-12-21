package net.playjfg.bosses.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.playjfg.bosses.BossesPlugin;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.bosses.titan.TitanEvent;
import net.playjfg.bosses.titan.TitanModule;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.message.MessageService;
import net.playjfg.minievents.libs.cloud.annotations.Argument;
import net.playjfg.minievents.libs.cloud.annotations.Command;
import net.playjfg.minievents.libs.cloud.annotations.Permission;
import net.playjfg.minievents.libs.cloud.annotations.suggestion.Suggestions;
import net.playjfg.minievents.libs.cloud.context.CommandContext;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * /titan admin commands, registered through MiniEventsAPI's Cloud AnnotationParser.
 *
 *   /titan start [spawn] | stop | setspawn <name> | delspawn <name> | spawns | reload
 *   /titan giveitem <player> [amount]
 */
@Permission("bosses.admin")
public final class TitanCommand {

    private final BossesPlugin plugin;
    private final TitanModule module;
    private final TitanAnchorItem anchor;

    public TitanCommand(@NotNull BossesPlugin plugin, @NotNull TitanModule module, @NotNull TitanAnchorItem anchor) {
        this.plugin = plugin;
        this.module = module;
        this.anchor = anchor;
    }

    @Suggestions("titan-spawns")
    public @NotNull List<String> suggestSpawns(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        Map<String, BossesConfig.SpawnPoint> spawns = plugin.settings().titan.spawns;
        if (spawns == null) return List.of();
        String lower = input.toLowerCase();
        return spawns.keySet().stream().filter(id -> id.startsWith(lower)).toList();
    }

    @Suggestions("titan-players")
    public @NotNull List<String> suggestPlayers(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        String lower = input.toLowerCase();
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(name -> name.toLowerCase().startsWith(lower))
                .toList();
    }

    @Command("titan")
    public void help(@NotNull CommandSourceStack source) {
        reply(source, "<gray>Titan <dark_gray>» <white>/titan start [spawn], stop, setspawn <name>, delspawn <name>, spawns, giveitem <player> [amount], reload");
    }

    @Command("titan start [spawn]")
    public void start(
            @NotNull CommandSourceStack source,
            @Nullable @Argument(value = "spawn", suggestions = "titan-spawns") String spawn
    ) {
        String message = switch (module.startNow(spawn)) {
            case STARTED -> "<green>The Titan has been summoned" + (spawn == null ? " at a random spawn." : " at <white>" + spawn + "<green>.");
            case MODULE_OFF -> "<red>The Titan is turned off. Turn it on in /minievent modules.";
            case ALREADY_RUNNING -> "<red>A Titan fight is already running.";
            case NO_SPAWNS -> "<red>No spawns are set. Use /titan setspawn <name>.";
            case SPAWN_NOT_FOUND -> "<red>Unknown spawn <white>" + spawn + "<red>. Check /titan spawns.";
            case WORLD_MISSING -> "<red>That spawn's world isn't loaded. Check config.yml.";
        };
        reply(source, message);
    }

    @Command("titan stop")
    public void stop(@NotNull CommandSourceStack source) {
        int stopped = MiniEventsAPI.getManager().stopAllByType(TitanEvent.TYPE_ID, EndReason.CANCELLED);
        reply(source, stopped > 0 ? "<yellow>The Titan was removed. No rewards were given." : "<red>No Titan fight is running.");
    }

    @Command("titan setspawn <name>")
    public void setSpawn(@NotNull CommandSourceStack source, @NotNull @Argument("name") String name) {
        if (!(source.getSender() instanceof Player player)) {
            reply(source, "<red>Only players can do this.");
            return;
        }
        plugin.saveTitanSpawn(name, player.getLocation());
        reply(source, "<green>Titan spawn <white>" + name.toLowerCase() + " <green>saved at your position.");
    }

    @Command("titan delspawn <name>")
    public void deleteSpawn(
            @NotNull CommandSourceStack source,
            @NotNull @Argument(value = "name", suggestions = "titan-spawns") String name
    ) {
        reply(source, plugin.deleteTitanSpawn(name)
                ? "<yellow>Titan spawn <white>" + name.toLowerCase() + " <yellow>deleted."
                : "<red>Unknown spawn <white>" + name + "<red>.");
    }

    @Command("titan spawns")
    public void listSpawns(@NotNull CommandSourceStack source) {
        Map<String, BossesConfig.SpawnPoint> spawns = plugin.settings().titan.spawns;
        if (spawns == null || spawns.isEmpty()) {
            reply(source, "<red>No Titan spawns are set.");
            return;
        }
        reply(source, "<gray>Titan spawns (<white>" + spawns.size() + "<gray>):");
        for (var entry : spawns.entrySet()) {
            BossesConfig.SpawnPoint p = entry.getValue();
            reply(source, " <dark_gray>- <white>" + entry.getKey() + " <gray>in " + p.world
                    + " at " + (int) Math.floor(p.x) + ", " + (int) Math.floor(p.y) + ", " + (int) Math.floor(p.z));
        }
    }

    @Command("titan giveitem <player> [amount]")
    public void giveItem(
            @NotNull CommandSourceStack source,
            @NotNull @Argument(value = "player", suggestions = "titan-players") String playerName,
            @Nullable @Argument("amount") Integer amount
    ) {
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            reply(source, "<red>Player <white>" + playerName + " <red>is not online.");
            return;
        }
        int count = Math.clamp(amount == null ? 1 : amount, 1, 36 * 64);
        anchor.give(target, count);
        reply(source, "<green>Gave <white>" + count + "x Titan Anchor <green>to <white>" + target.getName() + "<green>.");
    }

    @Command("titan reload")
    public void reload(@NotNull CommandSourceStack source) {
        try {
            plugin.reloadBosses();
            reply(source, "<green>Bosses config reloaded.");
        } catch (Exception ex) {
            reply(source, "<red>Reload failed, kept the old settings: <white>" + ex.getMessage());
        }
    }

    private static void reply(@NotNull CommandSourceStack source, @NotNull String miniMessage) {
        MessageService.send(source.getSender(), miniMessage);
    }
}
