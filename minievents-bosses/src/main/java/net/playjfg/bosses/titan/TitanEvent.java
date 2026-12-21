package net.playjfg.bosses.titan;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.item.TitanAnchorItem;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.bosses.titan.ability.AnchorThrowAbility;
import net.playjfg.bosses.titan.ability.EarthquakeAbility;
import net.playjfg.bosses.titan.ability.FighterSlavesAbility;
import net.playjfg.bosses.titan.ability.MagneticPullAbility;
import net.playjfg.bosses.titan.ability.TitanAbility;
import net.playjfg.bosses.titan.ability.TitaniumShellAbility;
import net.playjfg.bosses.titan.ability.TitanAwakeningAbility;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.event.EventState;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * One Titan fight. The boss is an iron golem whose real health is tracked here, so it can go past
 * the server's max-health cap. All boss logic runs on the boss's own entity scheduler (Folia-safe),
 * once per tick: abilities every tick, the rest once per second.
 */
public final class TitanEvent implements MiniEvent {

    public static final String TYPE_ID = "titan";

    /** Marks the boss entity, so its drops can be cleared even if the event is already gone. */
    public static final NamespacedKey BOSS_TAG = new NamespacedKey("bosses", "titan");
    /** Marks anything the fight spawned (minions, display entities). */
    public static final NamespacedKey SPAWNED_TAG = new NamespacedKey("bosses", "titan_spawned");

    private final UUID instanceId = UUID.randomUUID();
    private final Plugin plugin;
    private final BossesConfig.Titan config;
    private final String spawnName;
    private final Location spawn;
    private final BossRewardService rewards;
    private final TitanAnchorItem anchorItem;
    private final TitanModule module;

    private volatile EventState state = EventState.IDLE;
    private volatile @Nullable IronGolem boss;
    private volatile @Nullable ScheduledTask bossTask;

    private final double maxHealth;
    private volatile double health;
    private volatile boolean defeated;
    private long ticks;
    private int secondsPassed;

    private final Map<UUID, Damager> damagers = new ConcurrentHashMap<>();
    private final Set<UUID> barViewers = ConcurrentHashMap.newKeySet();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.WHITE, BossBar.Overlay.NOTCHED_10);

    // Abilities
    private final List<TitanAbility> abilities;
    private final Map<TitanAbility, Long> readyAt = new HashMap<>();
    private @Nullable TitanAbility active;
    private int activeTicks;
    private long nextAbilityAt;

    // Everything the fight spawned, removed when it ends.
    private final Set<Entity> spawned = ConcurrentHashMap.newKeySet();
    private final Set<IronGolem> minions = ConcurrentHashMap.newKeySet();

    // Titanium Shell
    private boolean frozen;

    // Titan Awakening (super ability) and enrage
    private final TitanAwakeningAbility awakening;
    private volatile boolean awakeningTriggered;
    private volatile boolean awakeningPending;
    private volatile boolean invulnerable;
    private double cooldownMultiplier = 1;
    private double gapMultiplier = 1;

    private volatile boolean shellActive;
    private volatile double shellReflect;
    private volatile double shellTaken;

    private volatile String shownHealth;
    private volatile String shownLeft = "";

    public TitanEvent(
            @NotNull Plugin plugin,
            @NotNull BossesConfig.Titan config,
            @NotNull String spawnName,
            @NotNull Location spawn,
            @NotNull BossRewardService rewards,
            @NotNull TitanAnchorItem anchorItem,
            @NotNull TitanModule module
    ) {
        this.plugin = plugin;
        this.config = config;
        this.spawnName = spawnName;
        this.spawn = spawn;
        this.rewards = rewards;
        this.anchorItem = anchorItem;
        this.module = module;
        this.maxHealth = Math.max(1, config.boss.health);
        this.health = maxHealth;
        this.shownHealth = format(maxHealth);

        BossesConfig.Abilities a = config.abilities;
        this.abilities = List.of(
                new FighterSlavesAbility(a.fighterSlaves),
                new EarthquakeAbility(a.earthquake),
                new TitaniumShellAbility(a.titaniumShell),
                new MagneticPullAbility(a.magneticPull),
                new AnchorThrowAbility(a.anchorThrow)
        );
        this.awakening = new TitanAwakeningAbility(config);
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

    // ---- Start ----

    @Override
    public void onStart(@NotNull EventContext context) {
        // onStart runs on the spawn location's region thread, so spawning here is safe.
        IronGolem golem = spawn.getWorld().spawn(spawn, IronGolem.class, CreatureSpawnEvent.SpawnReason.CUSTOM, this::setUp);
        boss = golem;
        module.track(golem, this);
        nextAbilityAt = Math.max(0, config.abilities.firstDelaySeconds) * 20L;

        bossTask = golem.getScheduler().runAtFixedRate(plugin, task -> tickBoss(), () -> stop(EndReason.CANCELLED), 1L, 1L);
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

    public static void setAttribute(@NotNull LivingEntity entity, @NotNull Attribute attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    // ---- Every tick, on the boss's thread ----

    private void tickBoss() {
        IronGolem golem = boss;
        if (golem == null || !golem.isValid() || state != EventState.ACTIVE) return;

        ticks++;
        tickAbilities();
        if (state != EventState.ACTIVE) return;
        if (ticks % 20 == 0) tickSecond(golem);
    }

    private void tickSecond(@NotNull IronGolem golem) {
        secondsPassed++;
        if (secondsPassed >= config.boss.maxSeconds()) {
            broadcastLines(config.messages.escaped, spawnTags());
            stop(EndReason.TIMEOUT);
            return;
        }

        if (!frozen) {
            keepOnLeash(golem);
            pickTarget(golem);
        }
        retargetMinions();

        shownLeft = formatTime(config.boss.maxSeconds() - secondsPassed);
        updateBar(golem);
    }

    private void tickAbilities() {
        if (awakeningPending) {
            awakeningPending = false;
            TitanAbility interrupted = active;
            if (interrupted != null) safeCancel(interrupted);
            active = awakening;
            activeTicks = 0;
            announce(awakening.message(), TagResolver.empty());
            awakening.start(this);
            return;
        }

        TitanAbility current = active;
        if (current != null) {
            activeTicks++;
            boolean done;
            try {
                done = current.tick(this, activeTicks);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Titan ability " + current.id() + " failed: " + ex);
                safeCancel(current);
                done = true;
            }
            if (done) {
                active = null;
                nextAbilityAt = ticks + Math.round(Math.max(0, config.abilities.gapSeconds) * 20L * gapMultiplier);
            }
            return;
        }

        if (ticks < nextAbilityAt || fighters(config.boss.targetRange).isEmpty()) return;

        List<TitanAbility> ready = new ArrayList<>();
        for (TitanAbility ability : abilities) {
            if (ability.enabled() && ticks >= readyAt.getOrDefault(ability, 0L) && ability.canUse(this)) ready.add(ability);
        }
        if (ready.isEmpty()) return;

        TitanAbility chosen = ready.get(ThreadLocalRandom.current().nextInt(ready.size()));
        readyAt.put(chosen, ticks + Math.round(Math.max(0, chosen.cooldownSeconds()) * 20L * cooldownMultiplier));
        active = chosen;
        activeTicks = 0;
        announce(chosen.message(), TagResolver.empty());
        chosen.start(this);
    }

    private void safeCancel(@NotNull TitanAbility ability) {
        try {
            ability.cancel(this);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Titan ability " + ability.id() + " failed to cancel: " + ex);
        }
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
        golem.setTarget(closestFighter(golem, config.boss.targetRange));
    }

    private void retargetMinions() {
        double range = config.abilities.fighterSlaves.targetRange;
        minions.removeIf(minion -> !minion.isValid());
        for (IronGolem minion : minions) {
            minion.getScheduler().run(plugin, t -> {
                LivingEntity current = minion.getTarget();
                if (current instanceof Player player && canFight(player)
                        && player.getLocation().distanceSquared(minion.getLocation()) <= range * range) return;
                minion.setTarget(closestFighter(minion, range));
            }, null);
        }
    }

    private static @Nullable Player closestFighter(@NotNull LivingEntity from, double range) {
        LivingEntity current = from instanceof org.bukkit.entity.Mob mob ? mob.getTarget() : null;
        if (current instanceof Player player && canFight(player)
                && player.getLocation().distanceSquared(from.getLocation()) <= range * range) {
            return player;
        }
        Player closest = null;
        double best = Double.MAX_VALUE;
        for (Player player : from.getLocation().getNearbyPlayers(range)) {
            if (!canFight(player)) continue;
            double distance = player.getLocation().distanceSquared(from.getLocation());
            if (distance < best) {
                best = distance;
                closest = player;
            }
        }
        return closest;
    }

    public static boolean canFight(@NotNull Player player) {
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

    // ---- Helpers for abilities (boss thread only) ----

    public @NotNull Plugin plugin() { return plugin; }
    public @NotNull BossesConfig.Titan config() { return config; }
    public @NotNull TitanAnchorItem anchorItem() { return anchorItem; }
    public @Nullable IronGolem boss() { return boss; }

    /** Fighting players within range that this thread is allowed to touch. */
    public @NotNull List<Player> fighters(double radius) {
        IronGolem golem = boss;
        if (golem == null || radius <= 0) return List.of();
        List<Player> out = new ArrayList<>();
        for (Player player : golem.getLocation().getNearbyPlayers(radius)) {
            if (canFight(player) && Bukkit.isOwnedByCurrentRegion(player)) out.add(player);
        }
        return out;
    }

    /** Damage that counts as coming from the boss. */
    public void hurt(@NotNull Player player, double amount) {
        IronGolem golem = boss;
        if (amount <= 0) return;
        if (golem != null) player.damage(amount, golem);
        else player.damage(amount);
    }

    /** The online player who has done the most damage, or null. */
    public @Nullable Player topDamager() {
        return damagers.entrySet().stream()
                .sorted(Comparator.comparingDouble((Map.Entry<UUID, Damager> e) -> e.getValue().damage).reversed())
                .map(e -> Bukkit.getPlayer(e.getKey()))
                .filter(p -> p != null && canFight(p))
                .findFirst().orElse(null);
    }

    /** Stops the boss from walking and attacking, for wind-ups. */
    public void freeze(boolean frozen) {
        IronGolem golem = boss;
        this.frozen = frozen;
        if (golem == null || !golem.isValid()) return;
        golem.setAI(!frozen);
        if (frozen) golem.setTarget(null);
    }

    /**
     * Spawns an entity that belongs to the fight: never saved, tagged, and removed when the fight ends.
     * Returns null if the spot isn't on this thread's region.
     */
    public <T extends Entity> @Nullable T spawnTracked(@NotNull Location at, @NotNull Class<T> type, @NotNull Consumer<T> setup) {
        if (!Bukkit.isOwnedByCurrentRegion(at)) return null;
        T entity = at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, e -> {
            e.setPersistent(false);
            e.getPersistentDataContainer().set(SPAWNED_TAG, PersistentDataType.STRING, instanceId.toString());
            setup.accept(e);
        });
        spawned.add(entity);
        return entity;
    }

    /** Removes a tracked entity after a delay, on its own thread. */
    public void removeLater(@NotNull Entity entity, long delayTicks) {
        Runnable remove = () -> {
            spawned.remove(entity);
            entity.remove();
        };
        if (delayTicks <= 0) {
            entity.getScheduler().run(plugin, t -> remove.run(), () -> spawned.remove(entity));
        } else {
            entity.getScheduler().runDelayed(plugin, t -> remove.run(), () -> spawned.remove(entity), delayTicks);
        }
    }

    public void addMinion(@NotNull IronGolem minion) {
        minions.add(minion);
    }

    public int aliveMinions() {
        minions.removeIf(minion -> !minion.isValid());
        return minions.size();
    }

    /** While true, hits on the boss do nothing (Awakening roar). */
    public void setInvulnerable(boolean invulnerable) {
        this.invulnerable = invulnerable;
    }

    /** After the Awakening: shorter cooldowns and gaps, faster movement, red boss bar. */
    public void enrage(double cooldownPercent, double gapPercent, double speedMultiplier) {
        cooldownMultiplier = Math.clamp(cooldownPercent / 100.0, 0.05, 10.0);
        gapMultiplier = Math.clamp(gapPercent / 100.0, 0.0, 10.0);
        // Cooldowns already running get shortened too.
        readyAt.replaceAll((ability, at) -> ticks + Math.round(Math.max(0, at - ticks) * cooldownMultiplier));
        bar.color(BossBar.Color.RED);
        IronGolem golem = boss;
        if (golem != null) {
            setAttribute(golem, Attribute.MOVEMENT_SPEED, config.boss.movementSpeed * Math.max(0.1, speedMultiplier));
            golem.getWorld().playSound(golem.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 2f, 0.8f);
        }
    }

    public void setShell(boolean active, double reflectPercent, double damageTakenPercent) {
        this.shellReflect = Math.max(0, reflectPercent) / 100.0;
        this.shellTaken = Math.max(0, damageTakenPercent) / 100.0;
        this.shellActive = active;
    }

    /** Sends a message to players near the boss. Null or empty does nothing. */
    public void announce(@Nullable String message, @NotNull TagResolver extra) {
        if (message == null || message.isBlank()) return;
        IronGolem golem = boss;
        if (golem == null) return;
        Component parsed = MessageService.parse(message, Placeholder.parsed("boss", config.boss.name), extra);
        for (Player player : golem.getLocation().getNearbyPlayers(Math.max(16, config.boss.barRadius))) {
            player.sendMessage(parsed);
        }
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
        Entity damager = event instanceof EntityDamageByEntityEvent byEntity ? byEntity.getDamager() : null;
        Player attacker = playerBehind(damager);
        if (attacker == null) {
            event.setCancelled(true);
            return;
        }

        if (invulnerable) {
            event.setCancelled(true);
            IronGolem golem = boss;
            if (golem != null) golem.getWorld().playSound(golem.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 2f);
            return;
        }

        double dealt = Math.max(0, event.getFinalDamage());
        if (shellActive) {
            IronGolem golem = boss;
            if (golem != null) {
                golem.getWorld().playSound(golem.getLocation(), Sound.BLOCK_ANVIL_LAND, 1f, 1.6f);
                golem.getWorld().spawnParticle(Particle.BLOCK, golem.getLocation().add(0, golem.getHeight() / 2, 0),
                        20, 0.6, 0.8, 0.6, Material.IRON_BLOCK.createBlockData());
            }
            if (damager instanceof Projectile) {
                event.setCancelled(true); // arrows bounce off the shell
                return;
            }
            double reflected = dealt * shellReflect;
            if (reflected > 0 && golem != null) {
                attacker.getScheduler().run(plugin, t -> attacker.damage(reflected, golem), null);
            }
            dealt *= shellTaken;
        }

        dealt = Math.min(dealt, health);
        event.setDamage(0);
        if (dealt <= 0) return;

        damagers.computeIfAbsent(attacker.getUniqueId(), id -> new Damager(attacker.getName())).damage += dealt;
        health -= dealt;
        shownHealth = format(health);
        bar.progress((float) Math.clamp(health / maxHealth, 0.0, 1.0));

        if (health <= 0) {
            defeated = true;
            stop(EndReason.COMPLETED);
            return;
        }

        // The super ability starts on the next boss tick, interrupting whatever is running.
        if (!awakeningTriggered && awakening.enabled()
                && health <= maxHealth * Math.clamp(config.awakening.healthPercent, 0.0, 100.0) / 100.0) {
            awakeningTriggered = true;
            awakeningPending = true;
        }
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
        TitanAbility current = active;
        active = null;
        shellActive = false;
        if (golem != null) {
            module.untrack(golem);
            boolean died = reason == EndReason.COMPLETED && defeated;
            // onEnd may run on another region's thread, so touch the boss on its own.
            Runnable finish = () -> {
                if (current != null) safeCancel(current);
                if (!golem.isValid()) return;
                golem.setGlowing(false);
                golem.setAI(true);
                if (died) golem.setHealth(0); // death animation. TitanListener clears the drops.
                else golem.remove();
            };
            if (!plugin.isEnabled()) golem.remove();
            else golem.getScheduler().run(plugin, t -> finish.run(), null);
        }
        removeSpawned();

        if (reason == EndReason.COMPLETED && defeated) {
            announceAndReward();
        }
        damagers.clear();
    }

    private void removeSpawned() {
        List<Entity> all = new ArrayList<>(spawned);
        all.addAll(minions);
        spawned.clear();
        minions.clear();
        for (Entity entity : all) {
            if (!plugin.isEnabled()) entity.remove();
            else entity.getScheduler().run(plugin, t -> entity.remove(), null);
        }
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
