package net.playjfg.minievents.events.dragonegg;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

final class PurpleGlow {
    private static final String PACKET_TEAM="jfg_drag_egg";
    private record AssignedTeam(String id,ScoreBoardTeamInfo info) {}
    // One shared list for everyone, to save memory with many players.
    private final Map<String,String> membership=new ConcurrentHashMap<>();
    private final Map<String,ScoreBoardTeamInfo> teams=new ConcurrentHashMap<>();
    private static final class Receiver {
        String shown;
        AssignedTeam displayedStyle;
        boolean dirty;
    }
    private final Map<UUID,Receiver> receivers=new ConcurrentHashMap<>();
    private final NamedTextColor color;
    private final PacketListenerAbstract listener;

    PurpleGlow(DragonEggEvent plugin) {
        var requested=NamedTextColor.NAMES.value(plugin.settings.text("tracking.glow-team-color").toLowerCase(Locale.ROOT));
        color=requested==null ? NamedTextColor.DARK_PURPLE : requested;
        listener=new PacketListenerAbstract(PacketListenerPriority.MONITOR) {
            @Override public void onPacketSend(PacketSendEvent event) {
                UUID viewer=event.getUser().getUUID();
                if (viewer==null || event.isCancelled() || event.getPacketType()!=PacketType.Play.Server.TEAMS) return;
                try { record(viewer,new WrapperPlayServerTeams(event)); }
                catch (RuntimeException ignored) { /* never break the real packet */ }
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(listener);
    }
    private void record(UUID id,WrapperPlayServerTeams packet) {
        String name=packet.getTeamName();
        if (PACKET_TEAM.equals(name)) return;
        switch (packet.getTeamMode()) {
            case CREATE, UPDATE -> packet.getTeamInfo().ifPresent(info -> teams.put(name,info));
            case REMOVE -> {
                teams.remove(name);
                membership.values().removeIf(name::equals);
            }
            case REMOVE_ENTITIES -> packet.getPlayers().forEach(player->membership.remove(player,name));
            default -> {}
        }
        if (packet.getTeamMode()==TeamMode.CREATE || packet.getTeamMode()==TeamMode.ADD_ENTITIES) {
            packet.getPlayers().forEach(player->membership.put(player,name));
            var view=receivers.get(id);
            if (view!=null) synchronized(view) {
                if (view.shown!=null && packet.getPlayers().contains(view.shown)) view.dirty=true;
            }
        }
    }
    void update(Player player,String carrier) {
        var view=receivers.computeIfAbsent(player.getUniqueId(),key -> new Receiver());
        synchronized(view) {
            String trueTeam=carrier==null ? null : membership.get(carrier);
            var style=new AssignedTeam(trueTeam,teams.get(trueTeam));
            if (Objects.equals(view.shown,carrier) && !view.dirty && Objects.equals(view.displayedStyle,style)) return;
            if (view.shown!=null) {
                send(player,new WrapperPlayServerTeams(PACKET_TEAM,TeamMode.REMOVE,(ScoreBoardTeamInfo)null));
                String previousTeam=membership.get(view.shown);
                if (previousTeam!=null && teams.containsKey(previousTeam)) {
                    send(player,new WrapperPlayServerTeams(previousTeam,TeamMode.ADD_ENTITIES,(ScoreBoardTeamInfo)null,view.shown));
                }
            }
            view.shown=carrier; view.displayedStyle=style; view.dirty=false;
            if (carrier!=null) {
                var original=style.info;
                var info=original==null ? new ScoreBoardTeamInfo(Component.empty(),Component.empty(),Component.empty(),
                    NameTagVisibility.ALWAYS,CollisionRule.ALWAYS,color,OptionData.NONE)
                    : new ScoreBoardTeamInfo(original.getDisplayName(),original.getPrefix(),original.getSuffix(),
                        original.getTagVisibility(),original.getCollisionRule(),color,original.getOptionData());
                send(player,new WrapperPlayServerTeams(PACKET_TEAM,TeamMode.CREATE,info,carrier));
            }
        }
    }
    private void send(Player viewer,WrapperPlayServerTeams packet) {
        PacketEvents.getAPI().getPlayerManager().sendPacketSilently(viewer,packet);
    }
    void forget(UUID id) { receivers.remove(id); }
    void shutdown() {
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        receivers.clear();
        membership.clear();
        teams.clear();
    }
}
