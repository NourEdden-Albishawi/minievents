package net.playjfg.minievents.events.dragonegg;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import me.serbob.donutdatabase.database.DatabaseManager;
import net.jfg.core.modules.crates.DonutCrateCore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;

final class Integrations {
    record Team(UUID id,String name,UUID leader,List<UUID> members) {}
    final DragonEggEvent plugin;
    final Map<UUID, Team> byId = new ConcurrentHashMap<>();
    final Set<UUID> missingTeams = ConcurrentHashMap.newKeySet();
    final Map<UUID, Optional<Team>> byPlayer = new ConcurrentHashMap<>();
    final Map<UUID, Team> fixtures = new HashMap<>();
    final boolean fixture;

    Integrations(DragonEggEvent plugin) {
        this.plugin=plugin;
        var s=plugin.settings;
        fixture=s.button("event.team-provider","CONFIG");
        var groups=s.y.getConfigurationSection("event.fixture-teams");
        if (fixture && groups != null) for (String name:groups.getKeys(false)) {
            var members=groups.getStringList(name).stream().map(Integrations::fixtureId).distinct().toList();
            if (!members.isEmpty()) {
                var team=new Team(UUID.nameUUIDFromBytes(("DragonEggFixture:"+name).getBytes(StandardCharsets.UTF_8)),
                    name,members.getFirst(),members);
                byId.put(team.id,team);
                for (UUID id:members) {
                    if (fixtures.put(id,team)!=null) throw new IllegalArgumentException("Player belongs to two fixture teams");
                    byPlayer.put(id,Optional.of(team));
                }
            }
        }
    }
    private static UUID fixtureId(String player) {
        return player.matches("[a-fA-F0-9-]{36}") ? UUID.fromString(player)
            : UUID.nameUUIDFromBytes(("OfflinePlayer:"+player).getBytes(StandardCharsets.UTF_8));
    }
    boolean available() { return fixture || Bukkit.getPluginManager().isPluginEnabled("JFGDatabase"); }
    static org.bukkit.Location serverSpawn() {
        var module=net.jfg.core.JFGCore.get().modules().get("spawnfix").orElse(null);
        if (module==null || !module.isEnabled()) return null;
        var config=module.getConfig();
        var world=Bukkit.getWorld(config.getString("spawn.world","worlds_spawn"));
        return world==null ? null : new org.bukkit.Location(world,config.getDouble("spawn.x"),
            config.getDouble("spawn.y"),config.getDouble("spawn.z"),(float)config.getDouble("spawn.yaw"),
            (float)config.getDouble("spawn.pitch"));
    }
    Team cached(UUID player) { return byPlayer.getOrDefault(player,Optional.empty()).orElse(null); }
    Team read(UUID player) {
        if (fixture) return fixtures.get(player);
        var db=DatabaseManager.getInstance().getDatabase();
        UUID id=db.getPlayerTeam(player);
        if (id==null) id=db.getTeamIdByLeaderId(player);
        Team team = id==null ? null : byId.get(id);
        if (id!=null && team==null) team=readTeam(id);
        byPlayer.put(player,Optional.ofNullable(team));
        return team;
    }
    Team readTeam(UUID id) {
        if (fixture) return byId.get(id);
        var db=DatabaseManager.getInstance().getDatabase();
        String name=db.getTeamName(id);
        UUID leader=db.getTeamLeader(id);
        if (name==null || leader==null) { byId.remove(id); missingTeams.add(id); return null; }
        var members=new LinkedHashSet<UUID>();
        members.add(leader);
        members.addAll(db.getTeamMembers(id));
        Team team=new Team(id,name,leader,List.copyOf(members));
        byId.put(id,team);
        missingTeams.remove(id);
        return team;
    }
    boolean member(UUID player,UUID team) {
        if (team==null) return false;
        var snapshot=byId.get(team);
        if (snapshot!=null) return snapshot.members.contains(player);
        var known=byPlayer.get(player);
        return known!=null && known.isPresent() && team.equals(known.get().id);
    }
    boolean currencyReady(String currency) {
        return switch (currency) {
            case "SHARDS" -> Bukkit.getPluginManager().isPluginEnabled("JFGCore") && Shards.ready();
            case "MONEY" -> Bukkit.getPluginManager().isPluginEnabled("Vault") && VaultBridge.provider()!=null;
            default -> false;
        };
    }
    boolean pay(UUID id,String currency,double amount) {
        if (amount<=0) return true;
        if (currency.equals("SHARDS")) return Shards.pay(id,amount);
        return VaultBridge.change(id,amount,true);
    }
    boolean charge(UUID id,String currency,double amount) {
        if (amount<=0) return true;
        if (!currencyReady(currency)) return false;
        if (currency.equals("SHARDS")) return Shards.charge(id,amount);
        return VaultBridge.change(id,amount,false);
    }
    private static final class VaultBridge {
        static Economy provider() {
            var registration=Bukkit.getServicesManager().getRegistration(Economy.class);
            return registration==null ? null : registration.getProvider();
        }
        static boolean change(UUID id,double amount,boolean deposit) {
            Economy e=provider();
            if (e==null) return false;
            var player=Bukkit.getOfflinePlayer(id);
            var response=deposit ? e.depositPlayer(player,amount) : e.withdrawPlayer(player,amount);
            return response!=null && response.transactionSuccess();
        }
    }
    private static final class Shards {
        static boolean ready() {
            var core=DonutCrateCore.getInstance();
            return core!=null && core.isEnabled() && core.getDonutCrateCoreCommand()!=null;
        }
        static boolean pay(UUID id,double amount) {
            if (!ready()) return false;
            var command=DonutCrateCore.getInstance().getDonutCrateCoreCommand();
            int shards=(int)Math.min(Integer.MAX_VALUE,Math.floor(amount));
            synchronized(command) {
                if (shards>Integer.MAX_VALUE-command.getKeys(id+".shards")) return false;
                command.giveKeys(id+".shards",shards);
            }
            return true;
        }
        static boolean charge(UUID id,double amount) {
            return ready() && DonutCrateCore.getInstance().getDonutCrateCoreCommand()
                .tryTakeKeys(id+".shards",(int)Math.ceil(amount));
        }
    }
}
