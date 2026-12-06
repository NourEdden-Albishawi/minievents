package net.playjfg.minievents.events.dragonegg;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

final class EventState {
    enum Phase { IDLE, RUNNING, PAUSED, FINISHED }
    enum Mode { HIDDEN, HELD, DROPPED, PLACED }
    record Point(String world, double x, double y, double z) {
        static Point of(Location loc) {
            return new Point(Objects.requireNonNull(loc.getWorld()).getName(), loc.getX(), loc.getY(), loc.getZ());
        }
        static Point read(ConfigurationSection y, String path) {
            if (!y.isString(path + ".world")) return null;
            return new Point(y.getString(path + ".world"), y.getDouble(path + ".x"),
                y.getDouble(path + ".y"), y.getDouble(path + ".z"));
        }
        Map<String,Object> document() {
            return Map.of("world",world,"x",x,"y",y,"z",z);
        }
        Location location() {
            World loaded = Bukkit.getWorld(world);
            return loaded == null ? null : new Location(loaded, x, y, z);
        }
        int bx() { return (int) Math.floor(x); }
        int by() { return (int) Math.floor(y); }
        int bz() { return (int) Math.floor(z); }
        boolean at(Point other) {
            return other != null && world.equals(other.world)
                && bx() == other.bx() && by() == other.by() && bz() == other.bz();
        }
        boolean near(Point other, double radius) {
            if (other == null || !world.equals(other.world)) return false;
            double dx=x-other.x, dy=y-other.y, dz=z-other.z;
            return dx*dx + dy*dy + dz*dz <= radius*radius;
        }
    }

    record Payment(UUID player, String currency, double amount, boolean inFlight) {}
    record Keepsake(UUID id,String team,long wonAt) {}
    final Path file;
    Phase phase = Phase.IDLE;
    Mode mode = Mode.HIDDEN;
    UUID cycle, token, holder, owner, team, trophyLeader;
    String ownerName = "", teamName = "", override = "auto";
    long end, pausedAt, earned, untilReward, offlineSince, trophyEnd, npcEnd, finishedAt;
    boolean active, npcsCreated;
    Point point, published;
    final Map<String, Point> staleBlocks = new LinkedHashMap<>();
    final Map<String, Payment> payments = new LinkedHashMap<>();
    final Set<UUID> winners = new LinkedHashSet<>();
    final Map<UUID,List<Keepsake>> keepsakes=new LinkedHashMap<>();
    final Set<UUID> tagged = new LinkedHashSet<>();
    final Map<UUID, String> winnerNames = new LinkedHashMap<>();

    EventState(Path file) { this.file = file; }

    void load() throws IOException, InvalidConfigurationException {
        if (!Files.isRegularFile(file)) return;
        var y = new YamlConfiguration();
        y.load(file.toFile());
        phase = Phase.valueOf(y.getString("phase", "IDLE"));
        mode = Mode.valueOf(y.getString("mode", "HIDDEN"));
        cycle = uuid(y.getString("cycle")); token = uuid(y.getString("token"));
        holder = uuid(y.getString("holder")); owner = uuid(y.getString("owner"));
        team = uuid(y.getString("team")); trophyLeader = uuid(y.getString("trophy-leader"));
        ownerName = y.getString("owner-name", ""); teamName = y.getString("team-name", "");
        override = y.getString("override", "auto");
        end=y.getLong("end"); pausedAt=y.getLong("paused-at"); earned=y.getLong("earned");
        untilReward=y.getLong("reward-elapsed"); offlineSince=y.getLong("offline-since");
        trophyEnd=y.getLong("trophy-end"); npcEnd=y.getLong("npc-end"); finishedAt=y.getLong("finished-at");
        active=y.getBoolean("active"); npcsCreated=y.getBoolean("npcs-created"); point=Point.read(y,"point");
        published=Point.read(y,"published");
        var old = y.getConfigurationSection("stale-blocks");
        if (old != null) for (String key : old.getKeys(false)) staleBlocks.put(key, Point.read(old,key));
        var due = y.getConfigurationSection("payments");
        if (due != null) for (String key : due.getKeys(false)) {
            payments.put(key, new Payment(uuid(due.getString(key+".player")), due.getString(key+".currency"),
                due.getDouble(key+".amount"), due.getBoolean(key+".in-flight")));
        }
        for (String id : y.getStringList("winners")) winners.add(uuid(id));
        for (String id : y.getStringList("keepsakes")) keepsakes.put(uuid(id),
            new ArrayList<>(List.of(new Keepsake(UUID.randomUUID(),teamName,finishedAt))));
        var gifts=y.getConfigurationSection("keepsakes");
        if (gifts!=null) for (String id:gifts.getKeys(false)) {
            List<Keepsake> awards=new ArrayList<>();
            for (var gift:gifts.getMapList(id)) awards.add(new Keepsake(uuid((String)gift.get("id")),
                (String)gift.get("team"),((Number)gift.get("won-at")).longValue()));
            if (!awards.isEmpty()) keepsakes.put(uuid(id),awards);
        }
        for (String id : y.getStringList("tagged")) tagged.add(uuid(id));
        var names = y.getConfigurationSection("winner-names");
        if (names != null) for (String id : names.getKeys(false)) winnerNames.put(uuid(id), names.getString(id, ""));
        if (mode != Mode.HIDDEN && (token == null || point == null || (mode == Mode.HELD && holder == null))) {
            throw new IOException("Egg state is inconsistent in " + file.getFileName());
        }
    }

    void save() throws IOException { write(file,snapshot(),true); }

    /** The whole event saved as text, ready to write to the file. */
    byte[] snapshot() {
        var y=new LinkedHashMap<String,Object>();
        y.put("phase",phase.name()); y.put("mode",mode.name()); y.put("cycle",str(cycle));
        y.put("token",str(token)); y.put("holder",str(holder)); y.put("owner",str(owner));
        y.put("team",str(team)); y.put("trophy-leader",str(trophyLeader)); y.put("owner-name",ownerName);
        y.put("team-name",teamName); y.put("override",override); y.put("end",end); y.put("paused-at",pausedAt);
        y.put("earned",earned); y.put("reward-elapsed",untilReward); y.put("offline-since",offlineSince);
        y.put("active",active); y.put("trophy-end",trophyEnd); y.put("npc-end",npcEnd); y.put("finished-at",finishedAt);
        y.put("npcs-created",npcsCreated);
        if (point!=null) y.put("point",point.document());
        if (published!=null) y.put("published",published.document());
        var stale=new LinkedHashMap<String,Object>();
        staleBlocks.forEach((key,pos) -> stale.put(key,pos.document()));
        y.put("stale-blocks",stale);
        var due=new LinkedHashMap<String,Object>();
        payments.forEach((key,p) -> due.put(key,Map.of("player",str(p.player),"currency",p.currency,
            "amount",p.amount,"in-flight",p.inFlight)));
        y.put("payments",due);
        y.put("winners",winners.stream().map(UUID::toString).toList());
        var gifts=new LinkedHashMap<String,Object>();
        keepsakes.forEach((id,awards)->gifts.put(id.toString(),awards.stream()
            .map(award->Map.of("id",award.id.toString(),"team",award.team,"won-at",award.wonAt)).toList()));
        y.put("keepsakes",gifts);
        y.put("tagged",tagged.stream().map(UUID::toString).toList());
        var names=new LinkedHashMap<String,String>();
        winnerNames.forEach((id,name) -> names.put(id.toString(),name));
        y.put("winner-names",names);
        var options=new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        return new Yaml(options).dump(y).getBytes(StandardCharsets.UTF_8);
    }

    /** Writes the file safely (never half-written). {@code force} makes sure it is on the disk now. */
    static void write(Path file,byte[] document,boolean force) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName()+".tmp");
        try (var channel = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING)) {
            var bytes = ByteBuffer.wrap(document);
            while (bytes.hasRemaining()) channel.write(bytes);
            if (force) channel.force(true);
        }
        for (int attempt=0;;attempt++) {
            try {
                Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                break;
            } catch (AccessDeniedException transientLock) {
                if (attempt>=6) throw transientLock;
                try { Thread.sleep(5L << attempt); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while saving the event journal",interrupted);
                }
            }
        }
    }
    private static String str(UUID id) { return id == null ? null : id.toString(); }
    private static UUID uuid(String id) { return id == null ? null : UUID.fromString(id); }
}
