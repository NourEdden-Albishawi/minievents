package net.playjfg.bosses.core;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Fight placeholders for TAB (or any PlaceholderAPI plugin). Damage and rank are per player.
 * %titan_...% is always the Titan; %bosses_...% is whichever boss is up. (PlaceholderAPI doesn't allow
 * "_" in the first part, so a boss like frost_warden can't have its own %frost_warden_...%.)
 *
 *   active  true while a fight is rising or running, otherwise false
 *   x y z world spawn  where the boss is
 *   health max percent left  the boss's health and time left
 *   damage rank  the viewing player's damage and place
 */
public final class BossPlaceholders extends PlaceholderExpansion {

    private final Plugin plugin;
    private final String identifier;
    private final Supplier<BossFight> fights;

    /** @param fights the fight to show, or null when there is none */
    public BossPlaceholders(@NotNull Plugin plugin, @NotNull String identifier, @NotNull Supplier<BossFight> fights) {
        this.plugin = plugin;
        this.identifier = identifier;
        this.fights = fights;
    }

    @Override public @NotNull String getIdentifier() { return identifier; }
    @Override public @NotNull String getAuthor() { return "Al3mid3x"; }
    @Override public @NotNull String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);
        BossFight fight = fights.get();

        if (key.equals("active")) return fight != null ? "true" : "false";
        if (fight == null) return "-";
        return fight.placeholder(key, player == null ? null : player.getUniqueId());
    }
}
