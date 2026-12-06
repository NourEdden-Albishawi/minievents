package net.playjfg.minievents.events.dragonegg;

import java.util.Map;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.serbob.donutworth.api.event.AsyncPostItemsSoldEvent;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

final class OptionalHooks {
    static final class Worth implements Listener {
        private final DragonEggEvent plugin;
        Worth(DragonEggEvent plugin) { this.plugin=plugin; }
        @EventHandler(priority=EventPriority.MONITOR)
        public void sale(AsyncPostItemsSoldEvent event) {
            var player=event.getPlayer();
            if (player != null && Double.isFinite(event.getPrice()) && event.getPrice()>0) {
                plugin.saleBonus(player.getUniqueId(),event.getPrice());
            }
        }
    }
    static final class Tags extends PlaceholderExpansion {
        private final DragonEggEvent plugin;
        Tags(DragonEggEvent plugin) { this.plugin=plugin; }
        @Override public String getIdentifier() { return "dragonegg"; }
        @Override public String getAuthor() { return "JFG"; }
        @Override public String getVersion() { return plugin.host.getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }
        @Override public String onRequest(OfflinePlayer player,String key) {
            if (!key.equalsIgnoreCase("tag")) return null;
            return player!=null && plugin.hasTag(player.getUniqueId()) ? plugin.settings.text("prizes.tag") : "";
        }
    }
}
