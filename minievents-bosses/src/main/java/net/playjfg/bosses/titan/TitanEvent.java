package net.playjfg.bosses.titan;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.event.EventState;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One Titan fight. The boss is an iron golem whose real health is tracked here, so it can go past
 * the server's max-health cap. All boss logic runs on the boss's own entity scheduler (Folia-safe).
 */
public final class TitanEvent implements MiniEvent {

    public static final String TYPE_ID = "titan";

    /** Marks the boss entity, so its drops can be cleared even if the event is already gone. */
    public static final NamespacedKey BOSS_TAG = new NamespacedKey("bosses", "titan");

    private final UUID instanceId = UUID.randomUUID();
    private final Plugin plugin;
    private final BossesConfig.Titan config;
    private final String spawnName;
    private final Location spawn;
    private final BossRewardService rewards;
    private final TitanModule module;

    private volatile EventState state = EventState.IDLE;
    private volatile @Nullable IronGolem boss;
    private volatile @Nullable ScheduledTask bossTask;

    private final double maxHealth;
    private volatile double health;
    private volatile boolean defeated;
    private int secondsPassed;

    private final Map<UUID, Damager> damagers = new ConcurrentHashMap<>();
    private final Set<UUID> barViewers = ConcurrentHashMap.newKeySet();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.WHITE, BossBar.Overlay.NOTCHED_10);

    private volatile String shownHealth;
    private volatile String shownLeft = "";

    public TitanEvent(
            @NotNull Plugin plugin,
            @NotNull BossesConfig.Titan config,
            @NotNull String spawnName,
            @NotNull Location spawn,
            @NotNull BossRewardService rewards,
            @NotNull TitanModule module
    ) {
        this.plugin = plugin;
        this.config = config;
        this.spawnName = spawnName;
        this.spawn = spawn;
        this.rewards = rewards;
        this.module = module;
        this.maxHealth = Math.max(1, config.boss.health);
        this.health = maxHealth;
        this.shownHealth = format(maxHealth);
    }

    // ---- MiniEvent basics ----

    @Override public @NotNull UUID getInstanceId() { return instanceId; }
    @Override public @NotNull String getTypeId() { return TYPE_ID; }
    @Override public @NotNull String getDisplayName() { return "Titan Boss"; }
    @Override public @NotNull EventState getState() { return state; }
    @Override public void setState(@NotNull EventState state) { this.state = state; }
    @Override public @NotNull Location getAnchorLocation() { return spawn; }

    /** The manager's own tick isn't needed: the boss runs on its entity scheduler instead. */
    @Override public long getTickInterval() { return 20L * 60; }
    @Override public void onTick(long elapsedTicks) {}

    @Override
    public @Nullable String getPlaceholder(@NotNull String key) {
        return switch (key) {
            case "health" -> shownHealth;
            case "max" -> format(maxHealth);
            case "left" -> shownLeft;
            case "spawn" -> spawnName;
            default -> null;
        };
    }

    public @Nullable IronGolem boss() {
        return boss;
    }

    // ---- Start ----

    @Override
    public void onStart(@NotNull EventContext context) {
        // onStart runs on the spawn location's region thread, so spawning here is safe.
        IronGolem golem = spawn.getWorld().spawn(spawn, IronGolem.class, CreatureSpawnEvent.SpawnReason.CUSTOM, this::setUp);
        boss = golem;
        module.track(golem, this);

        bossTask = golem.getScheduler().runAtFixedRate(plugin, task -> tickBoss(), () -> stop(EndReason.CANCELLED), 1L, 20L);
        if (bossTask == null) {
            stop(EndReason.CANCELLED);
            return;
        }

        spawn.getWorld().playSound(spawn, Sound.ENTITY_WITHER_SPAWN, 2f, 0.6f);
        broadcastLines(config.messages.start, spawnTags());
    }

    private void setUp(@NotNull IronGolem golem) {
        BossesConfig.Boss settings = config.boss;
        golem.customName(MessageService.parse(settings.name));
        golem.setCustomNameVisible(true);
        golem.setPlayerCreated(false);
        golem.setPersistent(false); // never saved with the chunk, so a crash can't leave a stray boss
        golem.getPersistentDataContainer().set(BOSS_TAG, PersistentDataType.STRING, instanceId.toString());

        setAttribute(golem, Attribute.SCALE, settings.scale);
        setAttribute(golem, Attribute.ATTACK_DAMAGE, settings.attackDamage);
        setAttribute(golem, Attribute.MOVEMENT_SPEED, settings.movementSpeed);
        setAttribute(golem, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 8));
        setAttribute(golem, Attribute.KNOCKBACK_RESISTANCE, 1.0);
    }

    private static void setAttribute(@NotNull LivingEntity entity, @NotNull Attribute attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    // ---- Every second, on the boss's thread ----

    private void tickBoss() {
        IronGolem golem = boss;
        if (golem == null || !golem.isValid() || state != EventState.ACTIVE) return;

        secondsPassed++;
        if (secondsPassed >= config.boss.maxSeconds()) {
            broadcastLines(config.messages.escaped, spawnTags());
            stop(EndReason.TIMEOUT);
            return;
        }

        keepOnLeash(golem);
        pickTarget(golem);

        shownLeft = formatTime(config.boss.maxSeconds() - secondsPassed);
        updateBar(golem);
    }

    private void keepOnLeash(@NotNull IronGolem golem) {
        double leash = config.boss.leashRadius;
        Location at = golem.getLocation();
        if (leash <= 0 || (at.getWorld().equals(spawn.getWorld()) && at.distanceSquared(spawn) <= leash * leash)) return;
        golem.setTarget(null);
        golem.teleportAsync(spawn);
    }

    /** Iron golems don't hunt players on their own, so point it at the closest one. */
    private void pickTarget(@NotNull IronGolem golem) {
        LivingEntity current = golem.getTarget();
        double range = config.boss.targetRange;
        if (current instanceof Player player && canFight(player)
                && player.getLocation().distanceSquared(golem.getLocation()) <= range * range) {
            return;
        }

        Player closest = null;
        double best = Double.MAX_VALUE;
        for (Player player : golem.getLocation().getNearbyPlayers(range)) {
            if (!canFight(player)) continue;
            double distance = player.getLocation().distanceSquared(golem.getLocation());
            if (distance < best) {
                best = distance;
                closest = player;
            }
        }
        golem.setTarget(closest);
    }

    private static boolean canFight(@NotNull Player player) {
        GameMode mode = player.getGameMode();
        return !player.isDead() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }

    private void updateBar(@NotNull IronGolem golem) {
        bar.name(MessageService.parse(config.messages.bar,
                Placeholder.parsed("boss", config.boss.name),
                Placeholder.unparsed("health", shownHealth),
                Placeholder.unparsed("max", format(maxHealth)),
                Placeholder.unparsed("left", shownLeft)));
        bar.progress((float) Math.clamp(health / maxHealth, 0.0, 1.0));

        Set<UUID> nearby = new HashSet<>();
        int radius = config.boss.barRadius;
        if (radius > 0) {
            for (Player player : golem.getLocation().getNearbyPlayers(radius)) {
                nearby.add(player.getUniqueId());
                if (barViewers.add(player.getUniqueId())) player.showBossBar(bar);
            }
        }
        barViewers.removeIf(id -> {
            if (nearby.contains(id)) return false;
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.hideBossBar(bar);
            return true;
        });
    }

    // ---- Damage (called by TitanListener, on the boss's thread) ----

    /**
     * Only player damage counts. The hit still plays its animation, but the vanilla health
     * never drops: the plugin's own health pool takes the damage instead.
     */
    public void handleDamage(@NotNull EntityDamageEvent event) {
        if (defeated || state != EventState.ACTIVE) {
            event.setCancelled(true);
            return;
        }
        Player attacker = event instanceof EntityDamageByEntityEvent byEntity ? playerBehind(byEntity.getDamager()) : null;
        if (attacker == null || attacker.getUniqueId().equals(nullSafeBossId())) {
            event.setCancelled(true);
            return;
        }

        double dealt = Math.min(Math.max(0, event.getFinalDamage()), health);
        event.setDamage(0);
        if (dealt <= 0) return;

        damagers.computeIfAbsent(attacker.getUniqueId(), id -> new Damager(attacker.getName())).damage += dealt;
        health -= dealt;
        shownHealth = format(health);
        bar.progress((float) Math.clamp(health / maxHealth, 0.0, 1.0));

        if (health <= 0) {
            defeated = true;
            stop(EndReason.COMPLETED);
        }
    }

    private @Nullable UUID nullSafeBossId() {
        IronGolem golem = boss;
        return golem == null ? null : golem.getUniqueId();
    }

    private static @Nullable Player playerBehind(@Nullable Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) return shooter;
        return null;
    }

    // ---- End ----

    @Override
    public void onEnd(@NotNull EndReason reason) {
        ScheduledTask task = bossTask;
        if (task != null) task.cancel();
        hideBarFromEveryone();

        IronGolem golem = boss;
        if (golem != null) {
            module.untrack(golem);
            boolean died = reason == EndReason.COMPLETED && defeated;
            // onEnd may run on another region's thread, so touch the boss on its own.
            Runnable finish = () -> {
                if (!golem.isValid()) return;
                if (died) golem.setHealth(0); // death animation. TitanListener clears the drops.
                else golem.remove();
            };
            if (!plugin.isEnabled()) golem.remove();
            else golem.getScheduler().run(plugin, t -> finish.run(), null);
        }

        if (reason == EndReason.COMPLETED && defeated) {
            announceAndReward();
        }
        damagers.clear();
    }

    private void announceAndReward() {
        broadcastLines(config.messages.killed, spawnTags());

        List<BossRewardService.Ranked> ranked = new ArrayList<>();
        for (Map.Entry<UUID, Damager> entry : damagers.entrySet()) {
            ranked.add(new BossRewardService.Ranked(entry.getKey(), entry.getValue().name, entry.getValue().damage));
        }
        ranked.sort(Comparator.comparingDouble(BossRewardService.Ranked::damage).reversed());

        List<BossRewardService.Ranked> top = ranked.subList(0, Math.min(3, ranked.size()));
        for (int i = 0; i < top.size(); i++) {
            BossRewardService.Ranked r = top.get(i);
            MessageService.broadcast(config.messages.winnerLine,
                    Placeholder.unparsed("place", String.valueOf(i + 1)),
                    Placeholder.unparsed("player", r.name()),
                    Placeholder.unparsed("damage", format(r.damage())));
        }
        rewards.give(List.copyOf(top));
    }

    private void stop(@NotNull EndReason reason) {
        MiniEventsAPI.getManager().stopEvent(instanceId, reason);
    }

    private void hideBarFromEveryone() {
        for (UUID id : barViewers) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.hideBossBar(bar);
        }
        barViewers.clear();
    }

    // ---- Helpers ----

    private void broadcastLines(@Nullable List<String> lines, @NotNull TagResolver resolver) {
        if (lines == null) return;
        for (String line : lines) MessageService.broadcast(line, resolver);
    }

    private @NotNull TagResolver spawnTags() {
        return TagResolver.resolver(
                Placeholder.parsed("boss", config.boss.name),
                Placeholder.unparsed("spawn", spawnName),
                Placeholder.unparsed("x", String.valueOf(spawn.getBlockX())),
                Placeholder.unparsed("y", String.valueOf(spawn.getBlockY())),
                Placeholder.unparsed("z", String.valueOf(spawn.getBlockZ())));
    }

    private static @NotNull String format(double value) {
        return String.valueOf((long) Math.ceil(Math.max(0, value)));
    }

    private static @NotNull String formatTime(int seconds) {
        seconds = Math.max(0, seconds);
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }

    private static final class Damager {
        final String name;
        double damage;

        Damager(String name) {
            this.name = name;
        }
    }
}
