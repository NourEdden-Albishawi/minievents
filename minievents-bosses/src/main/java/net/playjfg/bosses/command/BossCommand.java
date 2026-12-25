package net.playjfg.bosses.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.BossesPlugin;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.config.Texts;
import net.playjfg.bosses.item.BossItemMenu;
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
    private final BossItemMenu itemMenu;
    private final ResourcePackListener pack;

    public BossCommand(@NotNull BossesPlugin plugin, @NotNull BossRegistry bosses, @NotNull BossItems items,
                       @NotNull BossItemMenu itemMenu, @NotNull ResourcePackListener pack) {
        this.plugin = plugin;
        this.bosses = bosses;
        this.items = items;
        this.itemMenu = itemMenu;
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
        for (String line : texts().help) reply(source, line, tag("bosses", String.join(", ", bosses.ids())));
    }

    @Command("boss start <boss> [spawn]")
    @Permission(ADMIN)
    public void start(@NotNull CommandSourceStack source,
                      @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                      @Nullable @Argument(value = "spawn", suggestions = "boss-spawns") String spawn) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        Texts.Commands texts = texts();
        String message = switch (boss.startNow(spawn)) {
            case STARTED -> spawn == null ? texts.startedRandom : texts.started;
            case MODULE_OFF -> texts.moduleOff;
            case ALREADY_RUNNING -> texts.alreadyRunning;
            case NO_SPAWNS -> texts.noSpawns;
            case SPAWN_NOT_FOUND -> texts.unknownSpawn;
            case WORLD_MISSING -> texts.worldMissing;
        };
        reply(source, message, about(boss), tag("spawn", spawn == null ? "" : spawn));
    }

    @Command("boss stop <boss>")
    @Permission(ADMIN)
    public void stop(@NotNull CommandSourceStack source,
                     @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        int stopped = MiniEventsAPI.getManager().stopAllByType(boss.id(), EndReason.CANCELLED);
        reply(source, stopped > 0 ? texts().stopped : texts().notRunning, about(boss));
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
        reply(source, texts().spawnSaved, about(boss), tag("spawn", name.toLowerCase(Locale.ROOT)));
    }

    @Command("boss delspawn <boss> <name>")
    @Permission(ADMIN)
    public void deleteSpawn(@NotNull CommandSourceStack source,
                            @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId,
                            @NotNull @Argument(value = "name", suggestions = "boss-spawns") String name) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        reply(source, plugin.deleteSpawn(boss, name) ? texts().spawnDeleted : texts().unknownSpawn, about(boss),
                tag("spawn", name.toLowerCase(Locale.ROOT)));
    }

    @Command("boss spawns <boss>")
    @Permission(ADMIN)
    public void listSpawns(@NotNull CommandSourceStack source,
                           @NotNull @Argument(value = "boss", suggestions = "boss-types") String bossId) {
        BossModule boss = boss(source, bossId);
        if (boss == null) return;
        Map<String, BossesConfig.SpawnPoint> spawns = boss.settings().spawns();
        if (spawns == null || spawns.isEmpty()) {
            reply(source, texts().spawnListEmpty, about(boss));
            return;
        }
        reply(source, texts().spawnList, about(boss), tag("count", String.valueOf(spawns.size())));
        for (var entry : spawns.entrySet()) {
            BossesConfig.SpawnPoint p = entry.getValue();
            String points = boss.pointKinds().stream()
                    .map(kind -> p.entries(kind).size() + " " + kind).collect(Collectors.joining(", "));
            reply(source, texts().spawnLine, about(boss), tag("spawn", entry.getKey()), tag("world", p.world),
                    tag("x", String.valueOf((int) Math.floor(p.x))), tag("y", String.valueOf((int) Math.floor(p.y))),
                    tag("z", String.valueOf((int) Math.floor(p.z))), tag("points", points.isEmpty() ? "" : "(" + points + ")"));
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
        reply(source, texts().warpSaved, about(boss), tag("spawn", spawn.toLowerCase(Locale.ROOT)));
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
        reply(source, texts().pointAdded, about(boss), tag("kind", type), tag("at", entry.replace(",", ", ")),
                tag("spawn", spawn.toLowerCase(Locale.ROOT)), tag("count", String.valueOf(total[0])));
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
            reply(source, texts().pointLine, about(boss), tag("kind", Character.toUpperCase(kind.charAt(0)) + kind.substring(1)),
                    tag("points", entries.isEmpty() ? texts().noPoints : String.join(" | ", entries)));
        }
        reply(source, texts().warpLine, about(boss), tag("warp", point.warp == null || point.warp.isBlank() ? texts().noWarp : point.warp));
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
        reply(source, texts().pointsCleared, about(boss), tag("kind", type), tag("spawn", spawn.toLowerCase(Locale.ROOT)));
    }

    @Command("boss giveitem")
    @Permission(ADMIN)
    public void itemMenu(@NotNull CommandSourceStack source) {
        Player player = player(source);
        if (player != null) player.getScheduler().run(plugin, task -> itemMenu.open(player), null);
    }

    /** For the console, rewards and crates. */
    @Command("boss giveitem <player> <item> [amount]")
    @Permission(ADMIN)
    public void giveItem(@NotNull CommandSourceStack source,
                         @NotNull @Argument(value = "player", suggestions = "boss-players") String playerName,
                         @NotNull @Argument(value = "item", suggestions = "boss-items") String itemId,
                         @Nullable @Argument("amount") Integer amount) {
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            reply(source, texts().playerOffline, tag("player", playerName));
            return;
        }
        BossItemType type = BossItemType.fromId(itemId);
        if (type == null) {
            reply(source, texts().unknownItem, tag("item", itemId), tag("items", String.join(", ", BossItemType.ids())));
            return;
        }
        int count = Math.clamp(amount == null ? 1 : amount, 1, 36 * 64);
        items.give(target, items.create(type), count);
        reply(source, texts().itemGiven, tag("amount", String.valueOf(count)), tag("item", type.id()), tag("player", target.getName()));
    }

    @Command("boss reload")
    @Permission(ADMIN)
    public void reload(@NotNull CommandSourceStack source) {
        plugin.reloadBosses(error -> {
            if (error == null) reply(source, texts().reloaded);
            else reply(source, texts().reloadFailed, tag("error", String.valueOf(error.getMessage())));
        });
    }

    // ---- Helpers ----

    private @Nullable BossModule boss(@NotNull CommandSourceStack source, @NotNull String id) {
        BossModule boss = bosses.get(id);
        if (boss == null) reply(source, texts().unknownBoss, tag("id", id), tag("bosses", String.join(", ", bosses.ids())));
        return boss;
    }

    private boolean knownKind(@NotNull CommandSourceStack source, @NotNull BossModule boss, @NotNull String kind) {
        if (boss.pointKinds().contains(kind)) return true;
        reply(source, texts().unknownKind, about(boss), tag("kind", kind),
                tag("kinds", boss.pointKinds().isEmpty() ? texts().noKinds : String.join(", ", boss.pointKinds())));
        return false;
    }

    private @Nullable Player player(@NotNull CommandSourceStack source) {
        if (source.getSender() instanceof Player player) return player;
        reply(source, texts().onlyPlayers);
        return null;
    }

    private @Nullable BossesConfig.SpawnPoint spawn(@NotNull CommandSourceStack source, @NotNull BossModule boss, @NotNull String name) {
        Map<String, BossesConfig.SpawnPoint> spawns = boss.settings().spawns();
        BossesConfig.SpawnPoint point = spawns == null ? null : spawns.get(name.toLowerCase(Locale.ROOT));
        if (point == null) reply(source, texts().unknownSpawn, about(boss), tag("spawn", name));
        return point;
    }

    /** Points belong to a spawn's world, so the admin has to stand in it. */
    private boolean sameWorld(@NotNull CommandSourceStack source, @NotNull Player player, @NotNull BossModule boss, @NotNull String spawn) {
        BossesConfig.SpawnPoint point = spawn(source, boss, spawn);
        if (point == null) return false;
        if (player.getWorld().getName().equals(point.world)) return true;
        reply(source, texts().wrongWorld, about(boss), tag("world", point.world));
        return false;
    }

    private static @NotNull List<String> startingWith(@NotNull List<String> options, @NotNull String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

    private @NotNull Texts.Commands texts() {
        return plugin.settings().commands;
    }

    private static @NotNull TagResolver tag(@NotNull String name, @NotNull String value) {
        return Placeholder.unparsed(name, value);
    }

    private static @NotNull TagResolver about(@NotNull BossModule boss) {
        return TagResolver.resolver(tag("name", boss.name()), tag("id", boss.id()));
    }

    private static void reply(@NotNull CommandSourceStack source, @NotNull String miniMessage, @NotNull TagResolver... tags) {
        MessageService.send(source.getSender(), miniMessage, tags);
    }
}
