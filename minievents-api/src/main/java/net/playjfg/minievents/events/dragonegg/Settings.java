package net.playjfg.minievents.events.dragonegg;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.file.FileConfiguration;

final class Settings {
    record Box(String world, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        boolean contains(EventState.Point p) {
            return world.equalsIgnoreCase(p.world()) && p.x() >= minX && p.x() <= maxX
                && p.y() >= minY && p.y() <= maxY && p.z() >= minZ && p.z() <= maxZ;
        }
    }
    final FileConfiguration y;
    private FileConfiguration legacyMessages;
    private static final Pattern RAW_HEX=Pattern.compile("(?<!&)#([A-Fa-f0-9]{6})");
    private static final LegacyComponentSerializer LEGACY=LegacyComponentSerializer.builder()
        .character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    final ZoneId zone;
    final LocalTime from, until;
    final NavigableMap<Long, Double> tiers = new TreeMap<>();
    final Set<String> safeWorlds = new HashSet<>();
    final List<Box> boxes = new ArrayList<>();
    final List<List<String>> blocked = new ArrayList<>();
    final Map<String,String> commands = new LinkedHashMap<>();
    final String rootCommand;
    final EventState.Point initial, exposed;

    Settings(FileConfiguration y) {
        this.y=y;
        zone=ZoneId.of(text("event.zone"));
        from=LocalTime.parse(text("event.active-from"));
        until=LocalTime.parse(text("event.active-until"));
        initial=Objects.requireNonNull(EventState.Point.read(y,"locations.initial"),"locations.initial.world");
        exposed=Objects.requireNonNull(EventState.Point.read(y,"locations.exposed"),"locations.exposed.world");
        for (EventState.Point point : List.of(initial,exposed)) {
            if (point.world().isBlank() || !Double.isFinite(point.x()) || !Double.isFinite(point.y())
                    || !Double.isFinite(point.z())) throw new IllegalArgumentException("Invalid configured location");
        }
        tiers.put(0L,1.0);
        var section=y.getConfigurationSection("activity.tiers");
        if (section != null) for (String key : section.getKeys(false)) {
            double value=section.getDouble(key);
            if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid tier: "+key);
            tiers.put(Math.multiplyExact(60_000L,Math.max(0L,Long.parseLong(key))),value);
        }
        strings("restrictions.safe-zone.worlds").forEach(w -> safeWorlds.add(w.toLowerCase(Locale.ROOT)));
        for (var entry : y.getMapList("restrictions.safe-zone.boxes")) {
            boxes.add(new Box(Objects.toString(entry.get("world")), coordinate(entry,"min-x"),coordinate(entry,"min-y"),
                coordinate(entry,"min-z"),coordinate(entry,"max-x"),coordinate(entry,"max-y"),coordinate(entry,"max-z")));
        }
        for (String command : strings("restrictions.blocked-commands")) blocked.add(words(command));
        rootCommand=text("commands.root").toLowerCase(Locale.ROOT);
        if (!rootCommand.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Invalid commands.root");
        for (String key : List.of("status","compass","claim","start","pause","resume","reset","recall","activity","finish","test")) {
            String fallback=key.equals("test") ? "test" : "";
            String value=y.getString("commands."+key,fallback).toLowerCase(Locale.ROOT);
            if (!value.matches("[a-z0-9_-]+") || commands.containsKey(value)) throw new IllegalArgumentException("Invalid or duplicate commands."+key);
            commands.put(value,key);
        }
        commands.putIfAbsent("stop","finish");
        valid("event.team-provider","JFG","CONFIG");
        valid("activity.team-boost","NONE","SELL","XP","HASTE");
        valid("restrictions.safe-zone.mode","BLOCK_ENTRY","FORCE_PVP");
        valid("locations.void-destination","SPAWN","EXPOSED");
        valid("activity.reward-currency","SHARDS","MONEY");
        valid("tracking.compass-currency","SHARDS","MONEY");
        valid("prizes.currency","SHARDS","MONEY");
        for (String key : List.of("prizes.total","activity.reward-amount","activity.holder-shards","tracking.compass-price",
                "activity.health-bonus","activity.sale-percent","activity.xp-multiplier","tracking.movement-radius",
                "tracking.sound-volume","tracking.sound-pitch","restrictions.safe-zone.knockback")) {
            double amount=y.getDouble(key);
            if (!Double.isFinite(amount) || amount < 0 || amount > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid "+key);
        }
    }
    void valid(String path,String... modes) {
        if (!Arrays.asList(modes).contains(text(path))) throw new IllegalArgumentException("Invalid "+path);
    }
    private static double coordinate(Map<?,?> m,String name) {
        return Double.parseDouble(Objects.toString(m.get(name)));
    }
    boolean scheduled(long now) {
        LocalTime t=Instant.ofEpochMilli(now).atZone(zone).toLocalTime();
        return from.equals(until) || (from.isBefore(until) ? !t.isBefore(from) && t.isBefore(until)
            : !t.isBefore(from) || t.isBefore(until));
    }
    long eventEnd(long now) {
        var start=Instant.ofEpochMilli(now).atZone(zone);
        int days=integer("event.days",1,365);
        if (from.equals(until)) return start.plusDays(days).toInstant().toEpochMilli();
        LocalDate first=start.toLocalDate();
        LocalTime clock=start.toLocalTime();
        boolean wraps=from.isAfter(until);
        if (wraps && clock.isBefore(until)) first=first.minusDays(1);
        if (!wraps && !clock.isBefore(until)) first=first.plusDays(1);
        return first.plusDays(days-1L+(wraps?1L:0L)).atTime(until).atZone(zone).toInstant().toEpochMilli();
    }
    double multiplier(long ms) { return tiers.floorEntry(Math.max(0L,ms)).getValue(); }
    boolean safe(EventState.Point p) {
        return safeWorlds.contains(p.world().toLowerCase(Locale.ROOT)) || boxes.stream().anyMatch(b -> b.contains(p));
    }
    boolean blocked(String line) {
        var actual=words(line.startsWith("/") ? line.substring(1) : line);
        return blocked.stream().anyMatch(b -> actual.size()>=b.size() && actual.subList(0,b.size()).equals(b));
    }
    private static List<String> words(String command) {
        var parts=command.trim().toLowerCase(Locale.ROOT).split("\\s+");
        int ns=parts[0].lastIndexOf(':');
        if (ns>=0) parts[0]=parts[0].substring(ns+1);
        return List.of(parts);
    }
    boolean button(String name,String value) { return text(name).equals(value); }
    int integer(String path,int min,int max) { return Math.clamp(y.getInt(path),min,max); }
    long seconds(String path,int min) { return 1000L * Math.max(min,y.getInt(path)); }
    double number(String path) { return y.getDouble(path); }
    boolean yes(String path) { return y.getBoolean(path); }
    List<String> strings(String path) { return y.getStringList(path); }
    void useLegacyMessageDefaults(FileConfiguration old) { legacyMessages=old; }
    String text(String key) {
        String value=y.getString(key,"");
        if (legacyMessages!=null && key.startsWith("messages.") && y.getDefaults()!=null
            && Objects.equals(value,legacyMessages.getString(key))) {
            return y.getDefaults().getString(key,value);
        }
        return value;
    }
    String message(String key,Map<String,String> replacements) {
        String s=text("messages."+key);
        for (var e:replacements.entrySet()) s=s.replace("{"+e.getKey()+"}", e.getValue());
        return s;
    }
    Component component(String key,Map<String,String> replacements) {
        return formatted(message(key,replacements));
    }
    Component formatted(String input) { return LEGACY.deserialize(RAW_HEX.matcher(input).replaceAll("&#$1")); }
}
