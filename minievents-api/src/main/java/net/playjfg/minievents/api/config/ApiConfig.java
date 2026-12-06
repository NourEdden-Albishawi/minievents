package net.playjfg.minievents.api.config;

import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.annotation.Comment;

public final class ApiConfig extends OkaeriConfig {

    @Comment("Command messages. You can use MiniMessage colors like <red> or <gradient:...>")
    public String mustBePlayer = "<red>This command can only be executed by a player.";
    public String unknownEventType = "<red>Unknown event type: <white><type>";
    public String eventStarted = "<green>Started <white><event></white> at your location.";
    public String eventStopped = "<yellow>Stopped <white><count></white> active <white><type></white> event(s).";
    public String reloadSuccess = "<gradient:#00f260:#0575e6><bold>MINIEVENTS</bold></gradient> <gray>» <green>Reloaded <white><modules></white> module(s) in <white><ms>ms</white>.";

    @Comment("How /minievent next shows the upcoming events")
    public String nextHeader = "<gradient:#ff9a44:#fc6076><bold>UPCOMING EVENTS</bold></gradient>";
    public String nextLine = " <gray>• <white><type></white>: <yellow><time>";
    public String nextNone = " <gray>No scheduled events registered.";
}
