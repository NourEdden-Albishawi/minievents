package net.playjfg.minievents.api.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.minievents.api.MiniEventsPlugin;
import net.playjfg.minievents.api.config.ApiConfig;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.manager.EventManager;
import net.playjfg.minievents.api.manager.EventRegistry;
import net.playjfg.minievents.api.message.MessageService;
import net.playjfg.minievents.api.schedule.AutoScheduleManager;
import org.bukkit.entity.Player;
import org.incendo.cloud.annotations.Argument;
import org.incendo.cloud.annotations.Command;
import org.incendo.cloud.annotations.Permission;
import org.incendo.cloud.annotations.suggestion.Suggestions;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Set;

@Command("minievent|me")
public final class MiniEventCommands {

    private final MiniEventsPlugin plugin;
    private final EventRegistry registry;
    private final EventManager eventManager;
    private final AutoScheduleManager scheduleManager;

    public MiniEventCommands(
            @NotNull MiniEventsPlugin plugin,
            @NotNull EventRegistry registry,
            @NotNull EventManager eventManager,
            @NotNull AutoScheduleManager scheduleManager
    ) {
        this.plugin = plugin;
        this.registry = registry;
        this.eventManager = eventManager;
        this.scheduleManager = scheduleManager;
    }

    @Suggestions("eventTypes")
    public @NotNull Set<String> suggestEventTypes(CommandContext<CommandSourceStack> ctx, String input) {
        return registry.getRegisteredTypes();
    }

    @Command("start <type> [preset]")
    @Permission("minievents.admin")
    public void onStart(
            @NotNull CommandSourceStack source,
            @Argument(value = "type", suggestions = "eventTypes") @NotNull String type,
            @Argument("preset") @Nullable String preset
    ) {
        ApiConfig cfg = plugin.getApiConfig();
        if (!(source.getSender() instanceof Player player)) {
            MessageService.send(source.getSender(), cfg.mustBePlayer);
            return;
        }

        MiniEvent event = eventManager.createAndStart(type, new EventContext(player.getLocation(), preset));
        if (event == null) {
            MessageService.send(source.getSender(), cfg.unknownEventType,
                    Placeholder.unparsed("type", type));
        } else {
            MessageService.send(source.getSender(), cfg.eventStarted,
                    Placeholder.unparsed("event", event.getDisplayName()));
        }
    }

    @Command("stop <type>")
    @Permission("minievents.admin")
    public void onStop(
            @NotNull CommandSourceStack source,
            @Argument(value = "type", suggestions = "eventTypes") @NotNull String type
    ) {
        ApiConfig cfg = plugin.getApiConfig();
        int count = eventManager.stopAllByType(type, EndReason.CANCELLED);
        MessageService.send(source.getSender(), cfg.eventStopped,
                Placeholder.unparsed("count", String.valueOf(count)),
                Placeholder.unparsed("type", type));
    }

    @Command("next")
    @Permission("minievents.next")
    public void onNext(@NotNull CommandSourceStack source) {
        ApiConfig cfg = plugin.getApiConfig();
        var sender = source.getSender();
        MessageService.send(sender, cfg.nextHeader);

        var schedules = scheduleManager.getSchedules();
        if (schedules.isEmpty()) {
            MessageService.send(sender, cfg.nextNone);
            return;
        }

        for (String type : schedules.keySet()) {
            Duration left = scheduleManager.getTimeUntilNext(type);
            String formatted = String.format("%02dh %02dm %02ds",
                    left.toHours(), left.toMinutesPart(), left.toSecondsPart());
            MessageService.send(sender, cfg.nextLine,
                    Placeholder.unparsed("type", type.toUpperCase()),
                    Placeholder.unparsed("time", formatted));
        }
    }

    @Command("modules")
    @Permission("minievents.admin")
    public void onModules(@NotNull CommandSourceStack source) {
        if (!(source.getSender() instanceof Player player)) {
            MessageService.send(source.getSender(), plugin.getApiConfig().mustBePlayer);
            return;
        }
        plugin.getModulesMenu().open(player);
    }

    @Command("reload")
    @Permission("minievents.admin")
    public void onReload(@NotNull CommandSourceStack source) {
        long start = System.nanoTime();
        int reloadedModules = plugin.reloadAll();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;

        MessageService.send(source.getSender(), plugin.getApiConfig().reloadSuccess,
                Placeholder.unparsed("modules", String.valueOf(reloadedModules)),
                Placeholder.unparsed("ms", String.valueOf(elapsedMs)));
    }
}
