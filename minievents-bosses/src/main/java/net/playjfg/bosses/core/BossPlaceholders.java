package net.playjfg.bosses.core;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * %bosses_...% in PlaceholderAPI, see {@link PlaceholderValues} for what there is. A boss whose id is one word also has its
 * own, so %titan_health% is the same as %bosses_titan_health%. (PlaceholderAPI doesn't allow "_" in the first part.)
 */
public final class BossPlaceholders extends PlaceholderExpansion {

    private final Plugin plugin;
    private final String identifier;
    private final PlaceholderValues values;
    private final @Nullable BossModule boss;

    /** @param boss the only boss it's about, or null for all of them */
    public BossPlaceholders(@NotNull Plugin plugin, @NotNull String identifier, @NotNull PlaceholderValues values, @Nullable BossModule boss) {
        this.plugin = plugin;
        this.identifier = identifier;
        this.values = values;
        this.boss = boss;
    }

    @Override public @NotNull String getIdentifier() { return identifier; }
    @Override public @NotNull String getAuthor() { return "Al3mid3x"; }
    @Override public @NotNull String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, @NotNull String params) {
        return values.get(boss, player == null ? null : player.getUniqueId(), params.toLowerCase(Locale.ROOT));
    }
}
