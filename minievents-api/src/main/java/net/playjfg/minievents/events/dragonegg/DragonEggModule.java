package net.playjfg.minievents.events.dragonegg;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.playjfg.minievents.api.module.EventModule;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The 7-day Dragon Egg team event. Does nothing while turned off. */
public final class DragonEggModule implements EventModule {

    private final Plugin host;
    private final Set<String> registeredRoots = new HashSet<>();
    private volatile DragonEggEvent event;

    public DragonEggModule(@NotNull Plugin host) {
        this.host = host;
        register("dragonegg", List.of("degg"));
    }

    @Override public @NotNull String id() { return "dragonegg"; }
    @Override public @NotNull String displayName() { return "Dragon Egg (Teams)"; }
    @Override public @NotNull Material icon() { return Material.DRAGON_EGG; }

    @Override public @NotNull List<String> description() {
        return List.of("One egg, the whole server.", "Teams fight to hold it for 7 days.", "Setup: /dragonegg");
    }

    @Override public synchronized void enable() {
        if (event != null) return;
        DragonEggEvent next = new DragonEggEvent(host);
        next.enable();
        event = next;
        String root = next.settings.rootCommand;
        if (!root.equals("dragonegg") && !root.equals("degg")) register(root, List.of());
    }

    @Override public synchronized void disable() {
        DragonEggEvent current = event;
        event = null;
        if (current != null) current.disable();
    }

    /** The command always exists. While the event is off it just says "disabled". */
    private void register(String name, List<String> aliases) {
        if (!registeredRoots.add(name)) return;
        var map = Bukkit.getCommandMap();
        if (map.getCommand(name) != null && !aliases.isEmpty()) {
            host.getLogger().warning("/" + name + " is already used by another plugin; the Dragon Egg command may not work.");
        }
        Command command = new Command(name, "Dragon Egg team event", "/" + name, aliases) {
            @Override public boolean execute(@NotNull CommandSender sender, @NotNull String label, String @NotNull [] args) {
                DragonEggEvent current = event;
                if (current == null || !current.isEnabled()) {
                    sender.sendMessage(Component.text("The Dragon Egg event is disabled. Admins: /minievent modules", NamedTextColor.RED));
                    return true;
                }
                return current.onCommand(sender, this, label, args);
            }

            @Override public @NotNull List<String> tabComplete(@NotNull CommandSender sender, @NotNull String label, String @NotNull [] args) {
                DragonEggEvent current = event;
                if (current == null || !current.isEnabled()) return List.of();
                List<String> out = current.onTabComplete(sender, this, label, args);
                return out == null ? List.of() : out;
            }
        };
        map.register("minievents", command);
    }
}
