package net.playjfg.minievents.api.message;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.NotNull;

public final class MessageService {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private MessageService() {}

    public static @NotNull Component parse(@NotNull String input, @NotNull TagResolver... resolvers) {
        return MM.deserialize(input, resolvers);
    }

    public static void send(@NotNull Audience target, @NotNull String input, @NotNull TagResolver... resolvers) {
        if (input.isEmpty()) return;
        target.sendMessage(parse(input, resolvers));
    }

    public static void broadcast(@NotNull String input, @NotNull TagResolver... resolvers) {
        if (input.isEmpty()) return;
        Bukkit.getServer().sendMessage(parse(input, resolvers));
    }
}
