package net.playjfg.minievents.api.placeholder;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.playjfg.minievents.api.MiniEventsPlugin;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.manager.EventManager;
import net.playjfg.minievents.api.schedule.AutoScheduleManager;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Collection;
import java.util.Locale;
import java.util.stream.Collectors;

public final class MiniEventsPlaceholderExpansion extends PlaceholderExpansion {

    private final MiniEventsPlugin plugin;
    private final EventManager eventManager;
    private final AutoScheduleManager scheduleManager;

    public MiniEventsPlaceholderExpansion(
            @NotNull MiniEventsPlugin plugin,
            @NotNull EventManager eventManager,
            @NotNull AutoScheduleManager scheduleManager
    ) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.scheduleManager = scheduleManager;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "minievents";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Al3mid3x";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        String lower = params.toLowerCase(Locale.ROOT);

        if (lower.equals("active")) {
            Collection<MiniEvent> active = eventManager.getActiveEvents();
            return active.isEmpty() ? "None" : active.stream()
                    .map(MiniEvent::getDisplayName)
                    .collect(Collectors.joining(", "));
        }

        if (lower.equals("active_count")) {
            return String.valueOf(eventManager.getActiveEvents().size());
        }

        int underscore = lower.indexOf('_');
        if (underscore == -1) return null;

        String typeId = lower.substring(0, underscore);
        String key = lower.substring(underscore + 1);

        if (key.equals("next")) {
            Duration left = scheduleManager.getTimeUntilNext(typeId);
            return String.format("%02dh %02dm %02ds", left.toHours(), left.toMinutesPart(), left.toSecondsPart());
        }

        if (key.equals("next_seconds")) {
            return String.valueOf(scheduleManager.getTimeUntilNext(typeId).toSeconds());
        }

        MiniEvent activeEvent = eventManager.getActiveByType(typeId);

        if (key.equals("status")) {
            return activeEvent != null ? "ACTIVE" : "INACTIVE";
        }

        if (activeEvent == null) {
            return "None";
        }

        return switch (key) {
            case "name" -> activeEvent.getDisplayName();
            case "world" -> activeEvent.getAnchorLocation().getWorld() != null
                    ? activeEvent.getAnchorLocation().getWorld().getName() : "unknown";
            case "x" -> String.valueOf(activeEvent.getAnchorLocation().getBlockX());
            case "y" -> String.valueOf(activeEvent.getAnchorLocation().getBlockY());
            case "z" -> String.valueOf(activeEvent.getAnchorLocation().getBlockZ());
            default -> activeEvent.getPlaceholder(key);
        };
    }
}
