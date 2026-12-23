package net.playjfg.bosses.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.BossesPlugin;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossModule;
import net.playjfg.bosses.core.BossRegistry;
import net.playjfg.bosses.core.BossSettings;
import net.playjfg.bosses.pack.ResourcePackListener;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.message.MessageService;
import net.playjfg.minievents.libs.cloud.annotations.Argument;
import net.playjfg.minievents.libs.cloud.annotations.Command;
import net.playjfg.minievents.libs.cloud.annotations.Permission;
import net.playjfg.minievents.libs.cloud.annotations.suggestion.Suggestions;
import net.playjfg.minievents.libs.cloud.context.CommandContext;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * /boss commands for every boss in the {@link BossRegistry}, registered through MiniEventsAPI's Cloud AnnotationParser.
 *
 *   /boss start <boss> [spawn] | stop <boss> | join <boss> | pack
 *   /boss setspawn <boss> <name> | delspawn <boss> <name> | spawns <boss> | setwarp <boss> <spawn>
 *   /boss setpoint <boss> <spawn> <kind> | points <boss> <spawn> | clearpoints <boss> <spawn> <kind|all>
 *   /boss giveitem <player> <item> [amount] | reload
 */
public final class BossCommand {

    private static final String ADMIN = "bosses.admin";
    private static final String ALL = "all";

    private final BossesPlugin plugin;
    private final BossRegistry bosses;
    private final BossItems items;
    private final ResourcePackListener pack;

    public BossCommand(@NotNull BossesPlugin plugin, @NotNull BossRegistry bosses, @NotNull BossItems items,
                       @NotNull ResourcePackListener pack) {
        this.plugin = plugin;
        this.bosses = bosses;
        this.items = items;
        this.pack = pack;
    }

    // ---- Suggestions ----

    @Suggestions("boss-types")
    public @NotNull List<String> suggestBosses(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        return startingWith(bosses.ids(), input);
    }

    @Suggestions("boss-spawns")
    public @NotNull List<String> suggestSpawns(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        BossModule boss = typedBoss(ctx);
        Map<String, BossesConfig.SpawnPoint> spawns = boss == null ? null : boss.settings().spawns();
        return spawns == null ? List.of() : startingWith(List.copyOf(spawns.keySet()), input);
    }

    @Suggestions("boss-point-kinds")
    public @NotNull List<String> suggestPointKinds(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        BossModule boss = typedBoss(ctx);
        return boss == null ? List.of() : startingWith(boss.pointKinds(), input);
    }

    @Suggestions("boss-clear-kinds")
    public @NotNull List<String> suggestClearKinds(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        BossModule boss = typedBoss(ctx);
        if (boss == null) return List.of();
        List<String> kinds = new ArrayList<>(boss.pointKinds());
        kinds.add(ALL);
        return startingWith(kinds, input);
    }

    @Suggestions("boss-players")
    public @NotNull List<String> suggestPlayers(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        return startingWith(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), input);
    }

    @Suggestions("boss-items")
    public @NotNull List<String> suggestItems(@NotNull CommandContext<CommandSourceStack> ctx, @NotNull String input) {
        return startingWith(BossItemType.ids(), input);
    }

    /** The boss already typed earlier in the command, so the other suggestions match it. */
    private @Nullable BossModule typedBoss(@NotNull CommandContext<CommandSourceStack> ctx) {
        return bosses.get(ctx.<String>getOrDefault("boss", ""));
    }

    // ---- Everyone ----

    @Command("boss join <boss>")
    @Permission("bosses.join")
    public void join(@NotNull CommandSourceStack source,
                     @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId) {
        Player player = player(source);
        BossModule boss = player == null ? null : boss(source, bossId);
        if (boss == null) return;
        BossSettings settings = boss.settings();
        BossFight fight = boss.activeFight();
        BossesConfig.SpawnPoint point = fight != null && settings.spawns() != null
                ? settings.spawns().get(fight.spawnName()) : null;
        Location target = point == null ? null : point.warpLocation();
        if (target == null) {
            MessageService.send(player, settings.messages().joinNotRunning);
            return;
        }
        player.teleportAsync(target).thenAccept(done -> {
            if (done) MessageService.send(player, settings.messages().joinTeleported, Placeholder.parsed("boss", settings.boss().name));
        });
    }

    @Command("boss pack")
    @Permission("bosses.pack")
    public void pack(@NotNull CommandSourceStack source) {
        Player player = player(source);
        if (player != null) player.getScheduler().run(plugin, t -> pack.toggle(player), null);
    }

    // ---- Admin ----

    @Command("boss")
    @Permission(ADMIN)
    public void help(@NotNull CommandSourceStack source) {
        reply(source, "<gray>Bosses <dark_gray>» <white>/boss start|stop|join <boss>, setspawn|delspawn <boss> <name>, spawns <boss>,");
        reply(source, "<white>setwarp <boss> <spawn>, setpoint <boss> <spawn> <kind>, points <boss> <spawn>,");
        reply(source, "<white>clearpoints <boss> <spawn> <kind|all>, giveitem <player> <item> [amount], reload");
        reply(source, "<gray>Bosses: <white>" + String.join(", ", bosses.ids()));
    }

    @Command("boss start <boss> [spawn]")
    @Permission(ADMIN)
    public void start(@NotNull CommandSourceStack source,
                      @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                      @Nullable @Argument(value = "spawn", suggestions = "boss-spawns") String spawn) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        String name = boss.name();
        String message = switch (boss.startNow(spawn)) {
            case STARTED -> "<green>The " + name + " is rising" + (spawn == null ? " at a random spawn." : " at <white>" + spawn + "<green>.");
            case MODULE_OFF -> "<red>The " + name + " is turned off. Turn it on in /minievent modules.";
            case ALREADY_RUNNING -> "<red>A boss fight is already running. Only one boss can be up at a time.";
            case NO_SPAWNS -> "<red>No spawns are set. Use /boss setspawn " + boss.id() + " <name>.";
            case SPAWN_NOT_FOUND -> "<red>Unknown spawn <white>" + spawn + "<red>. Check /boss spawns " + boss.id() + ".";
            case WORLD_MISSING -> "<red>That spawn's world isn't loaded. Check the boss's file in the bosses folder.";
        };
        reply(source, message);
    }

    @Command("boss stop <boss>")
    @Permission(ADMIN)
    public void stop(@NotNull CommandSourceStack source,
                     @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        int stopped = MiniEventsAPI.getManager().stopAllByType(boss.id(), EndReason.CANCELLED);
        reply(source, stopped > 0
                ? "<yellow>The " + boss.name() + " was removed. No rewards were given."
                : "<red>No " + boss.name() + " fight is running.");
    }

    @Command("boss setspawn <boss> <name>")
    @Permission(ADMIN)
    public void setSpawn(@NotNull CommandSourceStack source,
                         @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                         @NotNull @Argument("name") String name) {
        Player player = player(source);
        BossModule boss = player == null ? null : boss(source, bossId);
        if (boss == null) return;
        plugin.saveSpawn(boss, name, player.getLocation());
        reply(source, "<green>" + boss.name() + " spawn <white>" + name.toLowerCase(Locale.ROOT) + " <green>saved at your position.");
    }

    @Command("boss delspawn <boss> <name>")
    @Permission(ADMIN)
    public void deleteSpawn(@NotNull CommandSourceStack source,
                            @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                            @NotNull @Argument(value = "name", suggestions = "boss-spawns") String name) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        reply(source, plugin.deleteSpawn(boss, name)
                ? "<yellow>" + boss.name() + " spawn <white>" + name.toLowerCase(Locale.ROOT) + " <yellow>deleted."
                : "<red>Unknown spawn <white>" + name + "<red>.");
    }

    @Command("boss spawns <boss>")
    @Permission(ADMIN)
    public void listSpawns(@NotNull CommandSourceStack source,
                           @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        Map<String, BossesConfig.SpawnPoint> spawns = boss.settings().spawns();
        if (spawns == null || spawns.isEmpty()) {
            reply(source, "<red>No " + boss.name() + " spawns are set.");
            return;
        }
        reply(source, "<gray>" + boss.name() + " spawns (<white>" + spawns.size() + "<gray>):");
        for (var entry : spawns.entrySet()) {
            BossesConfig.SpawnPoint p = entry.getValue();
            String points = boss.pointKinds().stream()
                    .map(kind -> p.entries(kind).size() + " " + kind).collect(Collectors.joining(", "));
            reply(source, " <dark_gray>- <white>" + entry.getKey() + " <gray>in " + p.world
                    + " at " + (int) Math.floor(p.x) + ", " + (int) Math.floor(p.y) + ", " + (int) Math.floor(p.z)
                    + (points.isEmpty() ? "" : " <dark_gray>(" + points + " points)"));
        }
    }

    @Command("boss setwarp <boss> <spawn>")
    @Permission(ADMIN)
    public void setWarp(@NotNull CommandSourceStack source,
                        @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                        @NotNull @Argument(value = "spawn", suggestions = "boss-spawns") String spawn) {
        Player player = player(source);
        BossModule boss = player == null ? null : boss(source, bossId);
        if (boss == null || !sameWorld(source, player, boss, spawn)) return;
        Location at = player.getLocation();
        plugin.editSpawn(boss, spawn, point -> point.warp = String.format(Locale.ROOT, "%.2f,%.2f,%.2f,%.1f,%.1f",
                at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch()));
        reply(source, "<green>/boss join now teleports players here for spawn <white>" + spawn.toLowerCase(Locale.ROOT) + "<green>.");
    }

    @Command("boss setpoint <boss> <spawn> <kind>")
    @Permission(ADMIN)
    public void setPoint(@NotNull CommandSourceStack source,
                         @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                         @NotNull @Argument(value = "spawn", suggestions = "boss-spawns") String spawn,
                         @NotNull @Argument(value = "kind", suggestions = "boss-point-kinds") String kind) {
        Player player = player(source);
        BossModule boss = player == null ? null : boss(source, bossId);
        if (boss == null || !sameWorld(source, player, boss, spawn)) return;
        String type = kind.toLowerCase(Locale.ROOT);
        if (!knownKind(source, boss, type)) return;

        Location at = player.getLocation();
        String entry = at.getBlockX() + "," + at.getBlockY() + "," + at.getBlockZ();
        int[] total = new int[1];
        plugin.editSpawn(boss, spawn, point -> {
            List<String> list = point.entries(type);
            if (!list.contains(entry)) list.add(entry);
            total[0] = list.size();
        });
        reply(source, "<green>Added a <white>" + type + "</white> point at <white>" + entry.replace(",", ", ")
                + "</white> for <white>" + spawn.toLowerCase(Locale.ROOT) + "</white> <gray>(" + total[0] + " now).");
    }

    @Command("boss points <boss> <spawn>")
    @Permission(ADMIN)
    public void listPoints(@NotNull CommandSourceStack source,
                           @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                           @NotNull @Argument(value = "spawn", suggestions = "boss-spawns") String spawn) {
        BossModule boss = boss(source, bossId);
        BossesConfig.SpawnPoint point = boss == null ? null : spawn(source, boss, spawn);
        if (point == null) return;
        for (String kind : boss.pointKinds()) {
            List<String> entries = point.entries(kind);
            reply(source, "<gray>" + Character.toUpperCase(kind.charAt(0)) + kind.substring(1) + " points: <white>"
                    + (entries.isEmpty() ? "none (random)" : String.join(" | ", entries)));
        }
        reply(source, "<gray>Join warp: <white>" + (point.warp == null || point.warp.isBlank() ? "the spawn itself" : point.warp));
    }

    @Command("boss clearpoints <boss> <spawn> <kind>")
    @Permission(ADMIN)
    public void clearPoints(@NotNull CommandSourceStack source,
                            @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                            @NotNull @Argument(value = "spawn", suggestions = "boss-spawns") String spawn,
                            @NotNull @Argument(value = "kind", suggestions = "boss-clear-kinds") String kind) {
        BossModule boss = boss(source, bossId);
        if (boss == null || spawn(source, boss, spawn) == null) return;
        String type = kind.toLowerCase(Locale.ROOT);
        if (!type.equals(ALL) && !knownKind(source, boss, type)) return;
        plugin.editSpawn(boss, spawn, point -> {
            for (String each : boss.pointKinds()) {
                if (type.equals(ALL) || type.equals(each)) point.entries(each).clear();
            }
        });
        reply(source, "<yellow>Cleared <white>" + type + "</white> points for <white>" + spawn.toLowerCase(Locale.ROOT) + "</white>. Random spots are used again.");
    }

    @Command("boss giveitem <player> <item> [amount]")
    @Permission(ADMIN)
    public void giveItem(@NotNull CommandSourceStack source,
                         @NotNull @Argument(value = "player", suggestions = "boss-players") String playerName,
                         @NotNull @Argument(value = "item", suggestions = "boss-items") String itemId,
                         @Nullable @Argument("amount") Integer amount) {
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            reply(source, "<red>Player <white>" + playerName + " <red>is not online.");
            return;
        }
        BossItemType type = BossItemType.fromId(itemId);
        if (type == null) {
            reply(source, "<red>Unknown item <white>" + itemId + "<red>. Items: <white>" + String.join(", ", BossItemType.ids()));
            return;
        }
        int count = Math.clamp(amount == null ? 1 : amount, 1, 36 * 64);
        ItemStack item = type.isTrophy() ? items.createTrophy(type, target.getName(), 1, "0") : items.create(type);
        items.give(target, item, count);
        reply(source, "<green>Gave <white>" + count + "x " + type.id() + " <green>to <white>" + target.getName() + "<green>.");
    }

    @Command("boss reload")
    @Permission(ADMIN)
    public void reload(@NotNull CommandSourceStack source) {
        plugin.reloadBosses(error -> {
            if (error == null) reply(source, "<green>Boss configs reloaded.");
            else reply(source, "<red>Reload failed, kept the old settings: <white>" + MiniMessage.miniMessage().escapeTags(String.valueOf(error.getMessage())));
        });
    }

    // ---- Helpers ----

    private @Nullable BossModule boss(@NotNull CommandSourceStack source, @NotNull String id) {
        BossModule boss = bosses.get(id);
        if (boss == null) reply(source, "<red>Unknown boss <white>" + id + "<red>. Bosses: <white>" + String.join(", ", bosses.ids()));
        return boss;
    }

    private static boolean knownKind(@NotNull CommandSourceStack source, @NotNull BossModule boss, @NotNull String kind) {
        if (boss.pointKinds().contains(kind)) return true;
        reply(source, "<red>Unknown kind <white>" + kind + "<red>. The " + boss.name() + " has: <white>" + (boss.pointKinds().isEmpty() ? "none" : String.join(", ", boss.pointKinds())));
        return false;
    }

    private static @Nullable Player player(@NotNull CommandSourceStack source) {
        if (source.getSender() instanceof Player player) return player;
        reply(source, "<red>Only players can do this.");
        return null;
    }

    private static @Nullable BossesConfig.SpawnPoint spawn(@NotNull CommandSourceStack source, @NotNull BossModule boss, @NotNull String name) {
        Map<String, BossesConfig.SpawnPoint> spawns = boss.settings().spawns();
        BossesConfig.SpawnPoint point = spawns == null ? null : spawns.get(name.toLowerCase(Locale.ROOT));
        if (point == null) reply(source, "<red>Unknown spawn <white>" + name + "<red>. Check /boss spawns " + boss.id() + ".");
        return point;
    }

    /** Points belong to a spawn's world, so the admin has to stand in it. */
    private static boolean sameWorld(@NotNull CommandSourceStack source, @NotNull Player player, @NotNull BossModule boss, @NotNull String spawn) {
        BossesConfig.SpawnPoint point = spawn(source, boss, spawn);
        if (point == null) return false;
        if (player.getWorld().getName().equals(point.world)) return true;
        reply(source, "<red>Stand in <white>" + point.world + "</white> (that spawn's world) to set its points.");
        return false;
    }

    private static @NotNull List<String> startingWith(@NotNull List<String> options, @NotNull String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

    private static void reply(@NotNull CommandSourceStack source, @NotNull String miniMessage) {
        MessageService.send(source.getSender(), miniMessage);
    }
}
