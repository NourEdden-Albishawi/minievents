package net.playjfg.bosses.core;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.fx.Effects;
import net.playjfg.bosses.core.fx.GroundFx;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Marks;
import net.playjfg.bosses.core.fx.Stage;
import net.playjfg.bosses.core.model.BossModel;
import net.playjfg.bosses.reward.BossRewardService;
import net.playjfg.minievents.api.MiniEventsAPI;
import net.playjfg.minievents.api.event.EndReason;
import net.playjfg.minievents.api.event.EventContext;
import net.playjfg.minievents.api.event.EventState;
import net.playjfg.minievents.api.event.MiniEvent;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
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
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * One boss fight, shared by every boss. The boss's real health is tracked here instead of on the mob,
 * so it can go past the server's max-health cap. All boss logic runs on the boss's own entity scheduler
 * (Folia-safe), once per tick: abilities every tick, the rest once per second.
 *
 * A boss extends this with its mob, abilities and ultimate, and overrides the hooks it needs.
 */
public abstract class BossFight implements MiniEvent, Stage {

    /** Marks the boss mob. The value is the boss's id. */
    public static final NamespacedKey BOSS_TAG = new NamespacedKey("bosses", "boss");
    /** Marks anything the fight spawned (minions, hitboxes, display entities). The value is the boss's id. */
    public static final NamespacedKey SPAWNED_TAG = new NamespacedKey("bosses", "boss_spawned");
    /** Marks a minion: fireproof, hunts players, can drop crafting items. */
    public static final NamespacedKey MINION_TAG = new NamespacedKey("bosses", "boss_minion");
    /** Marks a breakable object's hitbox, like a core fragment. Only players can damage it. */
    public static final NamespacedKey OBJECT_TAG = new NamespacedKey("bosses", "boss_object");
    /** The name tag template of a mob whose name shows its health. */
    private static final NamespacedKey NAME_TEMPLATE = new NamespacedKey("bosses", "name_template");

    private static final Color ENRAGED_GLOW = Color.fromRGB(0xFF3B2E);
    /** A roar takes about two seconds, and it can't roar over itself. */
    private static final int ROAR_TICKS = 50;
    private static final int HIT_SHOW_TICKS = 3;
    private static final List<String> COMMON_TAGS = List.of("left", "spawn", "x", "y", "z", "world", "damage", "rank");

    private final UUID instanceId = UUID.randomUUID();
    private final Plugin plugin;
    private final BossSettings config;
    private final String spawnName;
    private final Location spawn;
    private final BossRewardService rewards;
    private final BossModule module;

    private volatile EventState state = EventState.IDLE;
    /** The boss itself. The rider, if it has a mount. */
    private final BossBody main;
    /** A second boss it rides on, or null for most bosses. */
    private final @Nullable BossBody mount;
    /** Both of them, or just the boss. */
    private final List<BossBody> bodies;
    private final BossesConfig.Performance performance;
    private final Crowd crowd;
    private final BossSounds sounds;
    private final Effects fx = new Effects(this);
    private final GroundFx ground = new GroundFx(fx);
    private final Marks marks = new Marks(fx);
    private @Nullable Arena arena;
    private long nextRoarAt;
    /** When what every hit shows was shown the last time, see {@link #isNews}. */
    private final Map<String, Long> hitsShown = new ConcurrentHashMap<>();
    /** The mob the fight runs on: the mount while both live, then whichever is left. */
    private volatile @Nullable Mob boss;
    /** True while the rider may leave its mount, because both are being teleported. */
    private volatile boolean loose;
    private volatile @Nullable ScheduledTask bossTask;
    private volatile @Nullable ScheduledTask risingTask;
    private volatile boolean ended;
    private volatile BossScoreboard scoreboard = BossScoreboard.NONE;

    private final Object damageLock = new Object();
    private volatile boolean defeated;
    private long ticks;
    private int secondsPassed;

    private final Map<UUID, Damager> damagers = new ConcurrentHashMap<>();
    private volatile Standings standings = new Standings(System.nanoTime(), List.of(), Map.of());
    private final Map<UUID, Hit> lastHits = new ConcurrentHashMap<>();

    // Abilities. Made when the boss spawns, so a subclass is fully constructed by then.
    private List<BossAbility> abilities = List.of();
    private final Map<BossAbility, Long> readyAt = new HashMap<>();
    private @Nullable BossAbility active;
    private int activeTicks;
    private long nextAbilityAt;

    // Everything the fight spawned, removed when it ends.
    private final Set<Entity> spawned = ConcurrentHashMap.newKeySet();
    private final Set<Mob> minions = ConcurrentHashMap.newKeySet();
    private final Map<UUID, BossModel> minionModels = new ConcurrentHashMap<>();
    /** The models of everyone alive: the boss, its mount and the minions. Looked at on every swing. */
    private final List<BossModel> models = new CopyOnWriteArrayList<>();
    private final Hitboxes hitboxes;
    /** About where the boss is, for other threads. Never changed, only replaced. */
    private volatile Location whereabouts;
    /** Extra pieces of the normal mob, see onlyWithoutModel. */
    private final List<Entity> vanillaLook = new CopyOnWriteArrayList<>();
    private volatile boolean enraged;

    private boolean frozen;
    private boolean targetHeld;
    private volatile @Nullable Cage cage;

    private final Object chunkLock = new Object();
    private int @Nullable [] heldChunk;
    /** True while hurt() is dealing damage, so ability hits can be told apart from normal ones. */
    private volatile boolean abilityHit;
    private volatile boolean ownMelee;
    private volatile boolean meleeHit;
    private long nextMeleeAt;

    // Ultimate, stun and enrage
    private @Nullable BossAbility ultimate;
    private volatile boolean ultimateTriggered;
    private volatile boolean ultimatePending;
    private volatile double damageMultiplier = 1;
    private volatile boolean invulnerable;
    private double cooldownMultiplier = 1;
    private double gapMultiplier = 1;

    private volatile String shownLeft = "";
    private volatile String shownX, shownY, shownZ;

    protected BossFight(
            @NotNull Plugin plugin,
            @NotNull BossSettings config,
            @NotNull String spawnName,
            @NotNull Location spawn,
            @NotNull BossRewardService rewards,
            @NotNull BossModule module
    ) {
        this.plugin = plugin;
        this.config = config;
        this.spawnName = spawnName;
        this.spawn = spawn;
        this.rewards = rewards;
        this.module = module;
        BossesConfig.Boss stats = config.boss();
        this.main = new BossBody(plugin, config, barColor(), stats.name, stats.health, stats.scale, stats.attackDamage, stats.movementSpeed);
        BossesConfig.Mount beast = config.mount();
        this.mount = beast == null ? null : new BossBody(plugin, config, mountBarColor(), beast.name, beast.health, beast.scale,
                beast.attackDamage, beast.movementSpeed);
        this.bodies = mount == null ? List.of(main) : List.of(main, mount);
        this.performance = module.performance();
        this.crowd = new Crowd(this, performance.crowd);
        this.sounds = new BossSounds(plugin, module.id(), config.sounds(), module::hasPack, crowd::within, crowd::isLarge);
        this.hitboxes = new Hitboxes(this, module.hitboxes());
        this.whereabouts = spawn.clone();
        this.shownX = String.valueOf(spawn.getBlockX());
        this.shownY = String.valueOf(spawn.getBlockY());
        this.shownZ = String.valueOf(spawn.getBlockZ());
    }

    // ---- What each boss provides ----

    protected abstract @NotNull Class<? extends Mob> bossType();

    /** The mob it rides, for a boss whose settings have a {@link BossSettings#mount}. */
    protected @NotNull Class<? extends Mob> mountType() {
        throw new IllegalStateException(getTypeId() + " has mount settings but no mount type");
    }

    /** Boss bar color of the mount. Like {@link #barColor}, don't use fields here. */
    protected @NotNull BossBar.Color mountBarColor() {
        return BossBar.Color.WHITE;
    }

    /**
     * The boss or its mount died and the other one fights on alone, already on the ground. On the survivor's
     * thread, before its first tick alone. {@link #boss()} is the survivor from here on.
     */
    protected void onLeftAlone(@NotNull Mob survivor) {}

    protected abstract @NotNull List<BossAbility> createAbilities();

    /** The attack that fires once at the health threshold, or null for none. */
    protected abstract @Nullable BossAbility createUltimate();

    /** Boss-specific setup, before the mob joins the world. Name, tags and attributes are already set. Runs for the mount too. */
    protected void setUpBoss(@NotNull Mob mob) {}

    /** Right after the boss (or its mount) joined the world, on its thread. For anything the server may overwrite while spawning. */
    protected void onSpawned(@NotNull Mob mob) {}

    /** The 3D model (models/&lt;id&gt;.rig) this mob gets for players with the resource pack, or null for none. */
    protected @Nullable String modelOf(@NotNull Mob mob) {
        return null;
    }

    /** The color of the model's glowing parts, before it's enraged. */
    protected @NotNull Color modelGlow(@NotNull Mob mob) {
        return Color.WHITE;
    }

    /** Every tick while the fight runs, on the boss's thread. */
    protected void onFightTick(@NotNull Mob mob, long ticks) {}

    // ---- What each boss looks like ----

    /** What the place around the boss does by itself, or null for nothing. */
    protected @Nullable Arena createArena() {
        return null;
    }

    /** It has just appeared. On its thread. */
    protected void showArrival(@NotNull Mob mob) {}

    /** What flies off when players hit this mob. */
    protected @NotNull Look @NotNull [] chips(@NotNull Mob mob) {
        return new Look[]{Look.of(Material.STONE)};
    }

    /**
     * A normal hit landed. On the player's thread.
     *
     * @param mob who hit the player
     */
    protected void showHit(@NotNull Mob mob, @NotNull Player player) {}

    /** The ultimate is over and it's enraged now. On its thread. */
    protected void showEnraged(@NotNull Mob mob) {
        Look red = Look.bright(Material.RED_CONCRETE);
        fx.ring(mob.getLocation(), 1, 9, 9, 0.35f, red);
        ground.cracks(mob.getLocation(), 7, 5, 30, Look.of(Material.BLACKSTONE), red);
        ground.wave(mob.getLocation(), 1.5, 7, 0.8, 0.7, 50);
    }

    /**
     * Lets the boss hit every {@code interval} ticks instead of a mob's fixed once a second. Call every tick.
     * From then on the mob's built-in hits do nothing, so the two never add up. 0 or less = normal mob speed.
     * Abilities clear the target, which pauses this.
     */
    protected final void timedMelee(@NotNull Mob mob, int interval) {
        ownMelee = interval > 0;
        if (!ownMelee || ticks < nextMeleeAt || !mob.hasAI()) return;
        if (!(mob.getTarget() instanceof Player target) || !Bukkit.isOwnedByCurrentRegion(target) || !canFight(target)) return;
        Location at = mob.getLocation(), to = target.getLocation();
        if (!at.getWorld().equals(to.getWorld()) || Math.abs(to.getY() - at.getY()) > mob.getHeight()) return;
        double reach = mob.getWidth() / 2 + 2, dx = to.getX() - at.getX(), dz = to.getZ() - at.getZ();
        if (dx * dx + dz * dz > reach * reach || !mob.hasLineOfSight(target)) return;
        nextMeleeAt = ticks + interval;
        mob.swingMainHand();
        meleeHit = true;
        try {
            strike(mob, target);
        } finally {
            meleeHit = false;
        }
    }

    /** One normal hit of {@link #timedMelee}. */
    protected void strike(@NotNull Mob mob, @NotNull Player target) {
        mob.attack(target);
    }

    /** True for a built-in mob hit that has to be ignored, because the boss times its own (see timedMelee). */
    boolean ignoresHit() {
        return ownMelee && !meleeHit && !abilityHit;
    }

    /** Names of extra placeholders for the boss bar and name tag. Their values come from {@link #placeholder}. */
    protected @NotNull List<String> extraTags() {
        return List.of();
    }

    /** Updates the boss bar and name now instead of on the next second. Boss thread only. */
    protected final void refreshHud() {
        Mob mob = boss;
        if (mob != null && mob.isValid() && !ended) updateHud(mob);
    }

    /** The boss landed a normal hit (not an ability) that did damage. Runs on the player's thread. */
    protected void onMeleeHit(@NotNull Player player) {}

    /** One of the boss's abilities did damage through {@link #hurt}. Runs on the player's thread. */
    protected void onAbilityHit(@NotNull Player player) {}

    /** A minion landed a hit that did damage. Runs on the player's thread. */
    protected void onMinionHit(@NotNull Player player) {}

    /** A player right-clicked something the fight spawned. Runs on that entity's thread. */
    protected void onInteract(@NotNull Player player, @NotNull Entity entity) {}

    /** Boss bar color before it's enraged. Called from the constructor, so don't use fields here. */
    protected @NotNull BossBar.Color barColor() {
        return BossBar.Color.WHITE;
    }

    /**
     * Changes damage before it counts, for example while the boss is shielded.
     *
     * @return the new damage, or a negative number to block the hit completely
     */
    protected double modifyDamage(@NotNull Entity damager, @NotNull Player attacker, double damage) {
        return damage;
    }

    /** Players took this much off the boss's health. Runs on the boss's thread. */
    protected void onDamaged(double dealt) {}

    /** Played when a player hits the boss while it's invulnerable. */
    protected void onBlockedHit(@NotNull Mob mob) {}

    /** Death effect, on the boss's thread just before it dies. */
    protected void onDeathEffect(@NotNull Mob mob) {}

    /** The fight is over, for any reason. May run on another region's thread, so don't touch the boss here. */
    protected void onFightOver() {}

    // ---- MiniEvent basics ----

    @Override public @NotNull UUID getInstanceId() { return instanceId; }
    @Override public @NotNull String getTypeId() { return module.id(); }
    @Override public @NotNull String getDisplayName() { return module.displayName(); }
    @Override public @NotNull EventState getState() { return state; }
    @Override public void setState(@NotNull EventState state) { this.state = state; }
    @Override public @NotNull Location getAnchorLocation() { return spawn; }

    /** The manager's own tick isn't needed: the boss runs on its entity scheduler instead. */
    @Override public long getTickInterval() { return 20L * 60; }
    @Override public void onTick(long elapsedTicks) {}

    @Override
    public @Nullable String getPlaceholder(@NotNull String key) {
        return placeholder(key, null);
    }

    /**
     * Values for the boss bar, name tags and PlaceholderAPI. Safe from any thread.
     * damage and rank need a player; without one they show the no-damage text.
     */
    public @Nullable String placeholder(@NotNull String key, @Nullable UUID player) {
        return switch (key) {
            case "health" -> format(health());
            case "max" -> format(maxHealth());
            case "percent" -> String.valueOf((int) Math.ceil(health() / maxHealth() * 100));
            case "left" -> shownLeft;
            case "spawn" -> spawnName;
            case "x" -> shownX;
            case "y" -> shownY;
            case "z" -> shownZ;
            case "world" -> spawn.getWorld().getName();
            case "damage" -> {
                Damager d = player == null ? null : damagers.get(player);
                yield d == null ? config.hud().noDamageText : format(d.damage);
            }
            case "rank" -> {
                Integer rank = player == null ? null : standings().ranks.get(player);
                yield rank == null ? config.hud().noDamageText : "#" + rank;
            }
            case "fighters" -> String.valueOf(damagers.size());
            default -> null;
        };
    }

    /** Everyone's place at one moment. */
    private record Standings(long until, @NotNull List<BossRewardService.Ranked> best, @NotNull Map<UUID, Integer> ranks) {}

    /** Sorted at most a few times a second for everybody, instead of counting again for each player who looks. */
    private @NotNull Standings standings() {
        Standings known = standings;
        long now = System.nanoTime();
        if (known.until - now > 0) return known;
        List<BossRewardService.Ranked> best = ranked();
        Map<UUID, Integer> ranks = HashMap.newHashMap(best.size());
        int rank = 0;
        double last = Double.NaN;
        for (int i = 0; i < best.size(); i++) {
            if (best.get(i).damage() != last) rank = i + 1; // the same damage is the same place
            last = best.get(i).damage();
            ranks.put(best.get(i).id(), rank);
        }
        return standings = new Standings(now + 250_000_000L, best, ranks);
    }

    /** Players by damage so far, best first. May be a moment old. Any thread. */
    public @NotNull List<BossRewardService.Ranked> best() {
        return standings().best;
    }

    private @NotNull List<BossRewardService.Ranked> ranked() {
        List<BossRewardService.Ranked> ranked = new ArrayList<>(damagers.size());
        damagers.forEach((id, damager) -> ranked.add(new BossRewardService.Ranked(id, damager.name, damager.damage)));
        ranked.sort(Comparator.comparingDouble(BossRewardService.Ranked::damage).reversed());
        return ranked;
    }

    /** MiniMessage tags for every placeholder, as seen by this player (or nobody). */
    public @NotNull TagResolver tags(@Nullable UUID player) {
        TagResolver.Builder builder = TagResolver.builder().resolver(Placeholder.parsed("boss", config.boss().name));
        for (String key : List.of("health", "max", "percent")) {
            String value = placeholder(key, player);
            builder.resolver(Placeholder.unparsed(key, value == null ? "" : value));
        }
        return builder.resolver(commonTags(player)).build();
    }

    /** The same tags, but the name and health are those of one body. For its boss bar and name tag. */
    @NotNull TagResolver tags(@Nullable UUID player, @NotNull BossBody body) {
        return TagResolver.resolver(
                Placeholder.parsed("boss", body.name),
                Placeholder.unparsed("health", format(body.health)),
                Placeholder.unparsed("max", format(body.maxHealth)),
                Placeholder.unparsed("percent", String.valueOf(body.percent())),
                commonTags(player));
    }

    /** What differs from player to player. Put after other tags, these win. */
    @NotNull TagResolver playerTags(@NotNull String damage, @NotNull String rank) {
        return TagResolver.resolver(Placeholder.unparsed("damage", damage), Placeholder.unparsed("rank", rank));
    }

    private @NotNull TagResolver commonTags(@Nullable UUID player) {
        TagResolver.Builder builder = TagResolver.builder();
        for (String key : COMMON_TAGS) {
            String value = placeholder(key, player);
            builder.resolver(Placeholder.unparsed(key, value == null ? "" : value));
        }
        for (String key : extraTags()) {
            String value = placeholder(key, player);
            builder.resolver(Placeholder.unparsed(key, value == null ? "" : value));
        }
        return builder.build();
    }

    // ---- Bodies ----

    private @Nullable BossBody bodyOf(@NotNull Entity entity) {
        for (BossBody body : bodies) {
            if (body.is(entity)) return body;
        }
        return null;
    }

    /** Health left, of the boss and its mount together. */
    public double health() {
        double total = 0;
        for (BossBody body : bodies) total += Math.max(0, body.health);
        return total;
    }

    /** The boss while it's alive, or null. The rider, if it has a mount. */
    public @Nullable Mob rider() {
        return main.down ? null : main.mob;
    }

    /** The mount while it's alive, or null. */
    public @Nullable Mob mount() {
        BossBody beast = mount;
        return beast == null || beast.down ? null : beast.mob;
    }

    public double riderHealth() { return Math.max(0, main.health); }
    public double riderMaxHealth() { return main.maxHealth; }
    public double mountHealth() { return mount == null ? 0 : Math.max(0, mount.health); }
    public double mountMaxHealth() { return mount == null ? 0 : mount.maxHealth; }

    /** The configured movement speed of the boss or its mount, including enrage. */
    protected final double speedOf(@NotNull Mob mob) {
        BossBody body = bodyOf(mob);
        return body == null ? config.boss().movementSpeed : body.speed;
    }

    /** True if this is the boss getting on its own mount. */
    boolean isPair(@NotNull Entity rider, @NotNull Entity vehicle) {
        BossBody beast = mount;
        return beast != null && main.is(rider) && beast.is(vehicle);
    }

    /** True while nothing may take the boss off its mount. */
    boolean staysMounted(@NotNull Entity rider, @NotNull Entity vehicle) {
        return isPair(rider, vehicle) && !ended && !loose && rider() != null && mount() != null;
    }

    /**
     * Makes a mob's name show its health, from a template with <health>, <max> and <percent>.
     * The template is kept on the mob, so {@link #refreshHealthName} can update it later.
     */
    public static void setHealthName(@NotNull LivingEntity entity, @NotNull String template) {
        entity.getPersistentDataContainer().set(NAME_TEMPLATE, PersistentDataType.STRING, template);
        refreshHealthName(entity);
    }

    /** Updates a name set with {@link #setHealthName}. Call on the mob's own thread. */
    public static void refreshHealthName(@NotNull LivingEntity entity) {
        String template = entity.getPersistentDataContainer().get(NAME_TEMPLATE, PersistentDataType.STRING);
        if (template == null) return;
        AttributeInstance max = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = max == null ? entity.getHealth() : max.getValue();
        double health = Math.max(0, entity.getHealth());
        entity.customName(MessageService.parse(template,
                Placeholder.unparsed("health", format(health)),
                Placeholder.unparsed("max", format(maxHealth)),
                Placeholder.unparsed("percent", String.valueOf((int) Math.ceil(health / Math.max(1, maxHealth) * 100)))));
        entity.setCustomNameVisible(true);
    }

    private void refreshNameTag(@NotNull Mob mob, @NotNull BossBody body) {
        body.nameOutdated = false;
        mob.customName(MessageService.parse(config.hud().bossNameTag, tags(null, body)));
    }

    // ---- Start ----

    @Override
    public void onStart(@NotNull EventContext context) {
        // onStart runs on the spawn location's region thread, so spawning here is safe.
        int delay = Math.max(0, config.boss().risingDelaySeconds);
        if (delay == 0) {
            spawnBoss();
            return;
        }
        // Announce first, then wait quietly so players have time to reach the boss's world.
        broadcastLines(config.messages().rising, TagResolver.resolver(spawnTags(),
                Placeholder.unparsed("delay", String.valueOf(delay))));
        risingTask = Bukkit.getRegionScheduler().runDelayed(plugin, spawn, t -> {
            risingTask = null;
            if (!ended) spawnBoss();
        }, delay * 20L);
    }

    /** True while the rising message is out but the boss hasn't spawned yet. */
    public boolean isRising() {
        return risingTask != null && !ended;
    }

    private void spawnBoss() {
        abilities = createAbilities();
        ultimate = createUltimate();
        Mob mob = spawnBody(main, bossType());
        BossBody beast = mount;
        if (beast != null) {
            Mob rider = mob;
            mob = spawnBody(beast, mountType());
            mob.addPassenger(rider);
        }
        boss = mob;
        holdChunk(spawn);
        nextAbilityAt = Math.max(0, config.firstDelaySeconds()) * 20L;
        if (!startTicking(mob)) return;

        scoreboard = BossScoreboard.create(plugin, config.hud().scoreboard);
        scoreboard.sync(spawn.getWorld());
        arena = createArena();
        sound("spawn", spawn);
        showArrival(mob);
        broadcastLines(config.messages().start, spawnTags());
    }

    private @NotNull Mob spawnBody(@NotNull BossBody body, @NotNull Class<? extends Mob> type) {
        Mob mob = spawn.getWorld().spawn(spawn, type, CreatureSpawnEvent.SpawnReason.CUSTOM, m -> setUp(m, body));
        body.mob = mob;
        module.track(mob, this);
        onSpawned(mob);
        String modelId = modelOf(mob);
        if (modelId != null) {
            BossModel model = BossModel.create(this, mob, modelId, body.scale, modelGlow(mob), module::seesModels);
            body.model = model;
            if (model != null) {
                models.add(model);
                model.play("spawn", 0);
            }
        }
        return mob;
    }

    /** Runs the fight on this mob from now on. @return false if it's already gone, which ends the fight */
    private boolean startTicking(@NotNull Mob mob) {
        ScheduledTask task = mob.getScheduler().runAtFixedRate(plugin, t -> tickBoss(), () -> stop(EndReason.CANCELLED), 1L, 1L);
        bossTask = task;
        if (task == null) {
            stop(EndReason.CANCELLED);
            return false;
        }
        if (ended) task.cancel(); // it ended on another thread while this one was starting
        return true;
    }

    private void setUp(@NotNull Mob mob, @NotNull BossBody body) {
        BossesConfig.Boss settings = config.boss();
        refreshNameTag(mob, body);
        mob.setCustomNameVisible(true);
        mob.setPersistent(false); // never saved with the chunk, so a crash can't leave a stray boss
        mob.setSilent(true); // it has its own sounds, see BossSounds
        mob.getPersistentDataContainer().set(BOSS_TAG, PersistentDataType.STRING, getTypeId());

        setAttribute(mob, Attribute.SCALE, body.scale);
        setAttribute(mob, Attribute.ATTACK_DAMAGE, body.attackDamage);
        setAttribute(mob, Attribute.MOVEMENT_SPEED, body.speed);
        setAttribute(mob, Attribute.FOLLOW_RANGE, Math.max(16, settings.targetRange + 8));
        setAttribute(mob, Attribute.KNOCKBACK_RESISTANCE, 1.0);
        setUpBoss(mob);
    }

    public static void setAttribute(@NotNull LivingEntity entity, @NotNull Attribute attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    // ---- Every tick, on the boss's thread ----

    private void tickBoss() {
        Mob mob = boss;
        if (mob == null || !mob.isValid() || state != EventState.ACTIVE) return;

        BossBody beast = mount;
        if (beast != null && !defeated) {
            if (main.down && !main.buried) {
                split(main, beast);
                return;
            }
            if (beast.down && !beast.buried) {
                split(beast, main);
                return;
            }
            if (ticks % 10 == 0) keepMounted(mob);
        }

        ticks++;
        hitboxes.tick();
        if (state != EventState.ACTIVE) return; // an arrow finished it
        tickAbilities();
        if (state != EventState.ACTIVE) return;
        onFightTick(mob, ticks);
        // A crowd hits it many times in every tick. Everyone sees the new health once for all of these hits.
        boolean showHealth = ticks % Math.max(1, performance.healthTicks) == 0;
        for (BossBody body : bodies) {
            BossModel model = body.model;
            Mob its = body.mob;
            if (its == null || body.down) continue;
            if (showHealth) body.hud.showHealth(body);
            if (!Bukkit.isOwnedByCurrentRegion(its)) continue;
            if (showHealth && body.nameOutdated) refreshNameTag(its, body);
            if (model != null) model.tick();
        }
        BossModel walking = activeModel();
        if (arena != null) arena.tick(mob, walking == null ? 0 : walking.steps(), ticks);
        if (ticks % 20 == 0) tickSecond(mob);
    }

    /** The boss or its mount is dead: it leaves the fight, and the other one goes on alone. */
    private void split(@NotNull BossBody fallen, @NotNull BossBody survivor) {
        Mob dead = fallen.mob, alive = survivor.mob;
        if (dead == null || alive == null) return;
        fallen.buried = true;

        // Whatever was running may have needed them both. The ultimate goes on with the one that's left.
        BossAbility interrupted = active;
        if (interrupted != null && interrupted != ultimate) {
            active = null;
            safeCancel(interrupted);
            nextAbilityAt = ticks + Math.round(Math.max(0, config.gapSeconds()) * 20L * gapMultiplier);
        }
        frozen = false;
        targetHeld = false;
        ScheduledTask task = bossTask;
        if (task != null) task.cancel();
        boss = alive;
        fallen.hud.hideAll();

        dead.getScheduler().run(plugin, t -> {
            module.untrack(dead);
            dead.eject();
            dead.leaveVehicle();
            die(dead);
        }, null);
        ScheduledTask next = alive.getScheduler().run(plugin, t -> {
            if (ended) return;
            alive.leaveVehicle();
            alive.setAI(true);
            nextMeleeAt = ticks + 20;
            pickTarget(alive);
            onLeftAlone(alive);
            startTicking(alive);
        }, () -> stop(EndReason.CANCELLED));
        if (next == null) stop(EndReason.CANCELLED);
    }

    /** Puts the boss back on its mount if something separated them, even onto another thread. Mount's thread only. */
    private void keepMounted(@NotNull Mob beast) {
        Mob rider = rider();
        if (rider == null || mount() == null) return;
        Location at = beast.getLocation();
        ScheduledTask task = rider.getScheduler().run(plugin, t -> {
            if (ended || loose || rider() == null || mount() == null || beast.equals(rider.getVehicle())) return;
            if (Bukkit.isOwnedByCurrentRegion(beast)) beast.addPassenger(rider);
            else rider.teleportAsync(at);
        }, () -> riderLost());
        if (task == null) riderLost();
    }

    /** Another plugin removed the rider, so the fight could never be won. */
    private void riderLost() {
        if (!ended && !main.down) stop(EndReason.CANCELLED);
    }

    private void tickSecond(@NotNull Mob mob) {
        secondsPassed++;
        if (secondsPassed >= config.boss().maxSeconds()) {
            broadcastLines(config.messages().escaped, spawnTags());
            stop(EndReason.TIMEOUT);
            return;
        }

        if (!frozen) {
            keepOnLeash(mob);
            if (!targetHeld) pickTarget(mob);
        }
        retargetMinions();
        whereabouts = mob.getLocation();
        holdChunk(whereabouts);

        shownLeft = formatTime(config.boss().maxSeconds() - secondsPassed);
        updateHud(mob);
        scoreboard.sync(spawn.getWorld());
    }

    private void tickAbilities() {
        BossAbility special = ultimate;
        if (ultimatePending && special != null) {
            ultimatePending = false;
            BossAbility interrupted = active;
            if (interrupted != null) safeCancel(interrupted);
            active = special;
            activeTicks = 0;
            announce(special.message(), TagResolver.empty());
            sound(special.sound());
            special.start(this);
            return;
        }

        BossAbility current = active;
        if (current != null) {
            activeTicks++;
            boolean done;
            try {
                done = current.tick(this, activeTicks);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Boss ability " + current.id() + " failed: " + ex);
                safeCancel(current);
                done = true;
            }
            if (done) {
                active = null;
                nextAbilityAt = ticks + Math.round(Math.max(0, config.gapSeconds()) * 20L * gapMultiplier);
            }
            return;
        }

        if (ticks < nextAbilityAt) return;

        // The cheap checks first: this runs every tick until something can start.
        List<BossAbility> ready = null;
        for (BossAbility ability : abilities) {
            if (!ability.enabled() || ticks < readyAt.getOrDefault(ability, 0L)) continue;
            if (ready == null) ready = new ArrayList<>(abilities.size());
            ready.add(ability);
        }
        if (ready == null || !anyFighter(config.boss().targetRange)) return;
        ready.removeIf(ability -> !ability.canUse(this));
        if (ready.isEmpty()) return;

        BossAbility chosen = ready.get(ThreadLocalRandom.current().nextInt(ready.size()));
        readyAt.put(chosen, ticks + Math.round(Math.max(0, chosen.cooldownSeconds()) * 20L * cooldownMultiplier));
        active = chosen;
        activeTicks = 0;
        announce(chosen.message(), TagResolver.empty());
        sound(chosen.sound());
        chosen.start(this);
    }

    private void safeCancel(@NotNull BossAbility ability) {
        try {
            ability.cancel(this);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Boss ability " + ability.id() + " failed to cancel: " + ex);
        }
    }

    private void keepOnLeash(@NotNull Mob mob) {
        double leash = config.boss().leashRadius;
        Location at = mob.getLocation();
        if (loose || leash <= 0 || (at.getWorld().equals(spawn.getWorld()) && at.distanceSquared(spawn) <= leash * leash)) return;
        mob.setTarget(null);
        Mob rider = rider();
        if (mount() == null || rider == null || !Bukkit.isOwnedByCurrentRegion(rider)) {
            mob.teleportAsync(spawn); // a rider left behind is brought back by keepMounted
            return;
        }
        // A mount can't be teleported with its rider on, so they go one by one and meet at the spawn.
        loose = true;
        rider.leaveVehicle();
        CompletableFuture.allOf(rider.teleportAsync(spawn), mob.teleportAsync(spawn)).whenComplete((done, error) -> loose = false);
    }

    /** Many mobs don't hunt players on their own, so point it at the closest one. */
    private void pickTarget(@NotNull Mob mob) {
        mob.setTarget(closestFighter(mob, config.boss().targetRange));
    }

    /**
     * Keeps the boss's chunk loaded, so the fight goes on when everyone leaves the area.
     * Without this the chunk could unload and the fight would end with no message.
     */
    private void holdChunk(@NotNull Location at) {
        synchronized (chunkLock) {
            int x = at.getBlockX() >> 4, z = at.getBlockZ() >> 4;
            if (ended || !at.getWorld().equals(spawn.getWorld())) return;
            if (heldChunk != null && heldChunk[0] == x && heldChunk[1] == z) return;
            int[] old = heldChunk;
            heldChunk = new int[]{x, z};
            at.getWorld().addPluginChunkTicket(x, z, plugin);
            if (old != null) releaseChunk(old);
        }
    }

    private void releaseChunk(int @NotNull [] chunk) {
        if (!plugin.isEnabled()) return; // the server drops a disabled plugin's tickets itself
        Bukkit.getRegionScheduler().execute(plugin, spawn.getWorld(), chunk[0], chunk[1],
                () -> spawn.getWorld().removePluginChunkTicket(chunk[0], chunk[1], plugin));
    }

    private void retargetMinions() {
        double range = config.minionTargetRange();
        // Names are updated when health changes. This is only in case another plugin changed it without telling anyone.
        boolean names = secondsPassed % 5 == 0;
        minions.removeIf(minion -> !minion.isValid());
        for (Mob minion : minions) {
            minion.getScheduler().run(plugin, t -> {
                if (names) refreshHealthName(minion);
                LivingEntity current = minion.getTarget();
                if (current instanceof Player player && canFight(player) && !isCaged(player)
                        && player.getLocation().distanceSquared(minion.getLocation()) <= range * range) return;
                minion.setTarget(closestFighter(minion, range));
            }, null);
        }
    }

    private @Nullable Player closestFighter(@NotNull Mob from, double range) {
        LivingEntity current = from.getTarget();
        if (current instanceof Player player && canFight(player) && !isCaged(player)
                && player.getLocation().distanceSquared(from.getLocation()) <= range * range) {
            return player;
        }
        Player closest = null;
        double best = Double.MAX_VALUE;
        Location at = from.getLocation();
        for (Player player : crowd.within(at, range)) {
            if (!Bukkit.isOwnedByCurrentRegion(player) || !canFight(player) || isCaged(player)) continue;
            double distance = player.getLocation().distanceSquared(at);
            if (distance < best) {
                best = distance;
                closest = player;
            }
        }
        return closest;
    }

    private boolean isCaged(@NotNull Player player) {
        Cage current = cage;
        return current != null && current.player().equals(player.getUniqueId());
    }

    public static boolean canFight(@NotNull Player player) {
        GameMode mode = player.getGameMode();
        return !player.isDead() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }

    private void updateHud(@NotNull Mob mob) {
        Location at = mob.getLocation();
        if (!mob.isInvisible()) { // a hidden boss shouldn't be given away by the boss bar
            shownX = String.valueOf(at.getBlockX());
            shownY = String.valueOf(at.getBlockY());
            shownZ = String.valueOf(at.getBlockZ());
        }
        for (BossBody body : bodies) {
            Mob its = body.mob;
            if (its == null || body.down) continue;
            if (Bukkit.isOwnedByCurrentRegion(its)) refreshNameTag(its, body);
            body.hud.update(this, body, at);
        }
    }

    // ---- Helpers for abilities (boss thread only) ----

    /** True once the fight has ended. Anything spawned after that would never be cleaned up. */
    public boolean isOver() { return ended; }
    @Override public @NotNull Plugin plugin() { return plugin; }
    @Override public @NotNull BossesConfig.Visuals visuals() { return config.visuals(); }
    @Override public int spawnedCount() { return spawned.size(); }
    /** Blocks and items that fly around. */
    public @NotNull Effects fx() { return fx; }
    /** What the ground does. */
    public @NotNull GroundFx ground() { return ground; }
    /** Where attacks are going to land. */
    public @NotNull Marks marks() { return marks; }
    public @NotNull BossSettings settings() { return config; }
    public @Nullable Mob boss() { return boss; }
    public @NotNull String spawnName() { return spawnName; }

    /** Fixed spots of one kind set with /boss setpoint for this fight's spawn. Empty if none are set. */
    public @NotNull List<Location> fixedPoints(@NotNull String kind) {
        BossesConfig.SpawnPoint point = config.spawns() == null ? null : config.spawns().get(spawnName);
        return point == null ? List.of() : point.points(kind);
    }

    /** Fighting players within range that this thread is allowed to touch. */
    public @NotNull List<Player> fighters(double radius) {
        Mob mob = boss;
        if (mob == null || radius <= 0) return List.of();
        List<Player> out = new ArrayList<>();
        for (Player player : crowd.within(mob.getLocation(), radius)) {
            if (Bukkit.isOwnedByCurrentRegion(player) && canFight(player)) out.add(player);
        }
        return out;
    }

    /** For attacks that go for everyone at once. With very many players it's only some of them, a new choice every time. */
    public @NotNull List<Player> targets(double radius) {
        List<Player> players = fighters(radius);
        int most = performance.mostTargets;
        if (most <= 0 || players.size() <= most) return players;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < most; i++) Collections.swap(players, i, random.nextInt(i, players.size())); // the start of a shuffle
        return players.subList(0, most);
    }

    /** Like {@link #fighters}, but stops at the first one. */
    private boolean anyFighter(double radius) {
        Mob mob = boss;
        if (mob == null || radius <= 0) return false;
        for (Player player : crowd.within(mob.getLocation(), radius)) {
            if (Bukkit.isOwnedByCurrentRegion(player) && canFight(player)) return true;
        }
        return false;
    }

    /**
     * All players within so many blocks of a place, fighting or not. Cheap, so use this and not
     * {@link Location#getNearbyPlayers(double)}. Some may belong to another thread, so check that before touching them.
     */
    public @NotNull Collection<Player> playersNear(@NotNull Location at, double radius) {
        return crowd.within(at, radius);
    }

    /** So many players are around that every one of them is sent a bit less, see performance in config.yml. Any thread. */
    @Override
    public boolean isCrowded() {
        return crowd.isLarge();
    }

    /** Ticks between two movements of a 3D model. Any thread. */
    public int modelTicks() {
        return Math.clamp(crowd.isLarge() ? performance.crowdModelTicks : performance.modelTicks, 1, 5);
    }

    public boolean fewerModelPackets() {
        return performance.fewerModelPackets;
    }

    /** So many players can have frost on their screens at once. */
    public int screenFrostPlayers() {
        return performance.screenFrostPlayers;
    }

    @Override
    public int piecesPercent() {
        return inCrowd(Math.max(0, visuals().debrisPercent));
    }

    @Override
    public int mostPieces() {
        return inCrowd(visuals().maxDisplays);
    }

    private int inCrowd(int usual) {
        return isCrowded() ? usual * Math.clamp(performance.crowdEffectsPercent, 0, 100) / 100 : usual;
    }

    /** Damage that counts as coming from the boss. Remembers which attack it was, for death messages. */
    public void hurt(@NotNull Player player, double amount) {
        Mob mob = boss;
        if (amount <= 0) return;
        BossAbility current = active;
        lastHits.put(player.getUniqueId(), new Hit(current == null ? "melee" : current.hitCause(), System.currentTimeMillis()));
        abilityHit = true;
        try {
            if (mob != null) player.damage(amount, mob);
            else player.damage(amount);
        } finally {
            abilityHit = false;
        }
    }

    /** The attack that last hit this player through hurt(), if it was just now; otherwise "melee". */
    public @NotNull String recentHitCause(@NotNull UUID player) {
        Hit hit = lastHits.get(player);
        return hit != null && System.currentTimeMillis() - hit.at() < 1500 ? hit.cause() : "melee";
    }

    private record Hit(@NotNull String cause, long at) {}

    /** The online player who has done the most damage, or null. */
    public @Nullable Player topDamager() {
        Player best = null;
        double most = -1;
        for (Map.Entry<UUID, Damager> entry : damagers.entrySet()) {
            double damage = entry.getValue().damage;
            if (damage <= most) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !canFight(player)) continue;
            best = player;
            most = damage;
        }
        return best;
    }

    /** Stops the boss from walking and attacking, for wind-ups. */
    public void freeze(boolean frozen) {
        Mob mob = boss;
        this.frozen = frozen;
        if (mob == null || !mob.isValid()) return;
        mob.setAI(!frozen);
        if (frozen) mob.setTarget(null);
    }

    /**
     * Spawns an entity that belongs to the fight: never saved, tagged, and removed when the fight ends.
     * Returns null if the spot isn't on this thread's region.
     */
    @Override
    public <T extends Entity> @Nullable T spawnTracked(@NotNull Location at, @NotNull Class<T> type, @NotNull Consumer<T> setup) {
        if (!Bukkit.isOwnedByCurrentRegion(at)) return null;
        T entity = at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, e -> {
            e.setPersistent(false);
            e.getPersistentDataContainer().set(SPAWNED_TAG, PersistentDataType.STRING, getTypeId());
            setup.accept(e);
        });
        spawned.add(entity);
        return entity;
    }

    /** Removes a tracked entity after a delay, on its own thread. */
    @Override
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

    /** Turns a spawned mob into a minion: it hunts players and counts towards the alive limit. */
    public void addMinion(@NotNull Mob minion) {
        minion.getPersistentDataContainer().set(MINION_TAG, PersistentDataType.BYTE, (byte) 1);
        minion.setSilent(true);
        minions.add(minion);
        sound("minion-spawn", minion.getLocation());
    }

    /**
     * Same, and players with the resource pack see it as a 3D model (models/&lt;id&gt;.rig).
     *
     * @param glow the color of the model's glowing parts
     */
    public void addMinion(@NotNull Mob minion, @NotNull String modelId, @NotNull Color glow) {
        addMinion(minion);
        AttributeInstance size = minion.getAttribute(Attribute.SCALE);
        BossModel model = BossModel.create(this, minion, modelId, size == null ? 1 : size.getValue(), glow, module::seesModels);
        if (model == null) return;
        UUID uuid = minion.getUniqueId();
        minionModels.put(uuid, model);
        models.add(model);
        model.play("spawn", 0);
        Runnable gone = () -> {
            minionModels.remove(uuid);
            models.remove(model);
            model.close(); // does nothing after die()
        };
        ScheduledTask task = minion.getScheduler().runAtFixedRate(plugin, t -> {
            if (minion.isValid()) {
                model.tick();
                return;
            }
            t.cancel();
            if (minion.isDead()) model.die();
            gone.run();
        }, gone, 1L, 1L);
        if (task == null) gone.run();
    }

    void showMinionAttack(@NotNull Entity minion) {
        BossModel model = minionModels.get(minion.getUniqueId());
        if (model != null) model.attack();
        sound("minion-attack", minion.getLocation());
    }

    void showMinionHurt(@NotNull LivingEntity minion) {
        BossModel model = minionModels.get(minion.getUniqueId());
        if (model != null) model.hurt();
        if (ended) return;
        sound("minion-hurt", minion.getLocation());
        fx.burst(minion.getLocation().add(0, minion.getHeight() * 0.6, 0), 2, 0.9, minionChips());
    }

    void showMinionDeath(@NotNull LivingEntity minion) {
        if (ended) return;
        Location at = minion.getLocation().add(0, minion.getHeight() * 0.5, 0);
        sound("minion-death", at);
        fx.burst(at, 9, 1.8, minionChips());
        fx.puff(at, 5, 0.8, 0.5f, minionChips());
    }

    /** What flies off when players hit a minion. */
    protected @NotNull Look @NotNull [] minionChips() {
        return new Look[]{Look.of(Material.STONE)};
    }

    public int aliveMinions() {
        minions.removeIf(minion -> !minion.isValid());
        return minions.size();
    }

    /**
     * Plays one of the 3D model's clips on the boss. Does nothing for a boss or clip that has none.
     *
     * @param hitTicks when the attack lands, so the wind-up matches it. 0 = as drawn.
     */
    public void animate(@NotNull String clip, int hitTicks) {
        BossModel model = activeModel();
        if (model != null) model.play(clip, hitTicks);
    }

    /** Ends a clip that goes on until it's told to stop. */
    public void stopAnimation(@NotNull String clip) {
        BossModel model = activeModel();
        if (model != null) model.stop(clip);
    }

    /** Same, for either the rider or the mount. Null does nothing. */
    public void animate(@Nullable Mob mob, @NotNull String clip, int hitTicks) {
        BossModel model = modelFor(mob);
        if (model != null) model.play(clip, hitTicks);
    }

    public void stopAnimation(@Nullable Mob mob, @NotNull String clip) {
        BossModel model = modelFor(mob);
        if (model != null) model.stop(clip);
    }

    /** Same, for the rider and the mount together. */
    public void animateBoth(@NotNull String clip) {
        animate(rider(), clip, 0);
        animate(mount(), clip, 0);
    }

    public void stopBoth(@NotNull String clip) {
        stopAnimation(rider(), clip);
        stopAnimation(mount(), clip);
    }

    /** Another color for the boss's glowing parts, or null for its normal one. */
    protected final void setModelGlow(@Nullable Color glow) {
        Mob mob = boss;
        BossModel model = modelFor(mob);
        if (model != null) model.setGlow(glow != null ? glow : enraged ? ENRAGED_GLOW : modelGlow(mob));
    }

    private @Nullable BossModel activeModel() {
        return modelFor(boss);
    }

    /** The 3D model of the boss, the rider or the mount, or null if it has none. */
    public @Nullable BossModel modelFor(@Nullable Mob mob) {
        BossBody body = mob == null ? null : bodyOf(mob);
        return body == null ? null : body.model;
    }

    /** These belong to the look of the normal mob, so players who see the 3D model don't see them. */
    protected final void onlyWithoutModel(@NotNull Mob mob, @NotNull List<? extends Entity> entities) {
        if (modelOf(mob) == null) return;
        vanillaLook.clear();
        vanillaLook.addAll(entities);
        if (entities.isEmpty()) return;
        for (Player player : crowd.within(mob.getLocation(), 128)) {
            if (!Bukkit.isOwnedByCurrentRegion(player) || !module.seesModels(player)) continue;
            for (Entity entity : entities) player.hideEntity(plugin, entity);
        }
    }

    public @NotNull List<Entity> vanillaLook() {
        return vanillaLook;
    }

    /** The boss, its mount and the minions that have a 3D model, whether anyone sees it or not. Any thread. */
    @NotNull List<BossModel> models() {
        return models;
    }

    /** Whether this player sees 3D models instead of the normal mobs. Any thread. */
    boolean seesModel(@NotNull Player player) {
        return module.seesModels(player);
    }

    @NotNull Hitboxes hitboxes() {
        return hitboxes;
    }

    /** About where the boss is, at most a second old. Any thread. Don't change it. */
    @NotNull Location whereabouts() {
        return whereabouts;
    }

    /** Makes the boss invisible, with no name tag. Boss thread only. */
    public void setHidden(boolean hidden) {
        Mob mob = boss;
        if (mob == null || !mob.isValid()) return;
        mob.setInvisible(hidden);
        mob.setCustomNameVisible(!hidden);
    }

    /** Stops or resumes the automatic targeting, for abilities that steer the boss themselves. Boss thread only. */
    public void holdTarget(boolean hold) {
        targetHeld = hold;
        Mob mob = boss;
        if (mob == null || !mob.isValid()) return;
        if (hold) mob.setTarget(null);
        else if (!frozen && !ended) pickTarget(mob); // back to fighting now, not on the next second
    }

    /**
     * Marks a player as trapped: the boss and minions ignore them and can't hurt them, but abilities can.
     *
     * @param canBreak whether they can damage breakable objects themselves
     */
    public void cage(@NotNull Player player, boolean canBreak) {
        cage = new Cage(player.getUniqueId(), canBreak);
    }

    public void uncage() {
        cage = null;
    }

    private record Cage(@NotNull UUID player, boolean canBreak) {}

    /** Heals the boss, up to its max. With a mount, each one still alive gets its own share of the amount. */
    public void heal(double amount) {
        if (amount <= 0 || defeated) return;
        double all = maxHealth();
        for (BossBody body : bodies) {
            synchronized (damageLock) {
                if (body.down) continue;
                body.health = Math.min(body.maxHealth, body.health + amount * body.maxHealth / all);
            }
            body.nameOutdated = true;
        }
    }

    /** Full health of the boss and its mount together. */
    public double maxHealth() {
        double total = 0;
        for (BossBody body : bodies) total += body.maxHealth;
        return total;
    }

    /** Multiplies all damage the boss takes, for example 1.5 while it's stunned. 1 = normal. */
    public void setDamageMultiplier(double multiplier) {
        this.damageMultiplier = Math.max(0, multiplier);
    }

    /** While true, hits on the boss do nothing (while the ultimate is running). */
    public void setInvulnerable(boolean invulnerable) {
        this.invulnerable = invulnerable;
    }

    /** After the ultimate: shorter cooldowns and gaps, faster movement, red boss bar. */
    public void enrage(double cooldownPercent, double gapPercent, double speedMultiplier) {
        cooldownMultiplier = Math.clamp(cooldownPercent / 100.0, 0.05, 10.0);
        gapMultiplier = Math.clamp(gapPercent / 100.0, 0.0, 10.0);
        // Cooldowns already running get shortened too.
        readyAt.replaceAll((ability, at) -> ticks + Math.round(Math.max(0, at - ticks) * cooldownMultiplier));
        for (BossBody body : bodies) {
            body.hud.setColor(BossBar.Color.RED);
            body.speed = body.baseSpeed * Math.max(0.1, speedMultiplier);
            BossModel model = body.model;
            if (model != null) {
                model.setGlow(ENRAGED_GLOW);
                if (!body.down) model.play("roar", 0);
            }
            Mob its = body.mob;
            if (its != null && !body.down && Bukkit.isOwnedByCurrentRegion(its)) {
                setAttribute(its, Attribute.MOVEMENT_SPEED, body.speed);
            }
        }
        enraged = true;
        Mob mob = boss;
        if (mob == null || !mob.isValid()) return;
        sound("enrage");
        roar();
        showEnraged(mob);
    }

    // ---- Sounds. Each has a name, see sounds.txt ----

    /** A sound at this place. Any thread. */
    public void sound(@NotNull String name, @NotNull Location at) {
        sound(name, at, 1);
    }

    /** @param pitch 1 = as it is */
    public void sound(@NotNull String name, @NotNull Location at, double pitch) {
        sounds.play(name, at, null, (float) pitch);
    }

    /** A sound the boss makes itself. It moves along with it. Boss's thread. */
    public void sound(@NotNull String name) {
        sound(boss, name);
    }

    /** The same for either the rider or the mount. Null does nothing. */
    public void sound(@Nullable Mob mob, @NotNull String name) {
        if (mob == null || !Bukkit.isOwnedByCurrentRegion(mob)) return;
        BossModel model = modelFor(mob);
        sounds.play(name, mob.getLocation(), model == null ? null : model.voice(), 1);
    }

    /** It roars, or its mount does. Not again while it's still at it. Boss's thread. */
    public void roar() {
        Mob throat = config.mount() == null ? boss : mount();
        if (throat == null || ticks < nextRoarAt) return;
        nextRoarAt = ticks + ROAR_TICKS;
        sound(throat, "roar");
    }

    /** Sends a message to players near the boss. Null or empty does nothing. */
    public void announce(@Nullable String message, @NotNull TagResolver extra) {
        if (message == null || message.isBlank()) return;
        Mob mob = boss;
        if (mob == null) return;
        Component parsed = MessageService.parse(message, Placeholder.parsed("boss", config.boss().name), extra);
        for (Player player : crowd.within(mob.getLocation(), Math.max(16, config.boss().barRadius))) {
            player.sendMessage(parsed);
        }
    }

    // ---- Damage (called by BossListener, on the boss's thread) ----

    /**
     * Only player damage counts. The hit still plays its animation, but the vanilla health
     * never drops: the plugin's own health pool takes the damage instead.
     */
    public void handleDamage(@NotNull EntityDamageEvent event) {
        BossBody body = bodyOf(event.getEntity());
        Mob struck = body == null ? null : body.mob;
        if (struck == null || body.down || defeated || state != EventState.ACTIVE) {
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
            if (isNews("blocked")) onBlockedHit(struck);
            return;
        }

        double dealt = Math.max(0, event.getFinalDamage());
        dealt = modifyDamage(damager, attacker, dealt);
        if (dealt < 0) {
            event.setCancelled(true);
            return;
        }
        dealt *= damageMultiplier;

        event.setDamage(0);
        boolean won;
        // The boss and its mount can be on different threads for a moment, while they are teleported.
        synchronized (damageLock) {
            dealt = Math.min(dealt, body.health);
            if (dealt <= 0) return;
            damagers.computeIfAbsent(attacker.getUniqueId(), id -> new Damager(attacker.getName())).damage += dealt;
            body.health -= dealt;
            if (body.health <= 0) body.down = true; // the other one, if any, goes on alone from the next tick
            won = main.down && (mount == null || mount.down);
            if (won) defeated = true;
        }
        onDamaged(dealt);
        body.nameOutdated = true;
        BossModel model = body.model;
        if (model != null) model.hurt();
        showDamage(struck, body, event instanceof EntityDamageByEntityEvent byEntity && byEntity.isCritical());

        if (won) {
            stop(EndReason.COMPLETED);
            return;
        }

        // The ultimate starts on the next boss tick, interrupting whatever is running.
        if (!ultimateTriggered && ultimate != null && ultimate.enabled()
                && health() <= maxHealth() * Math.clamp(config.ultimateHealthPercent(), 0.0, 100.0) / 100.0) {
            ultimateTriggered = true;
            ultimatePending = true;
        }
    }

    /** A hit on the boss can be heard and seen. The pitch climbs as the boss weakens. */
    private void showDamage(@NotNull Mob mob, @NotNull BossBody body, boolean crit) {
        boolean showCrit = crit && isNews("crit"), showHurt = isNews("hurt");
        if (!showCrit && !showHurt) return;
        Location at = mob.getLocation().add(0, mob.getHeight() * 0.6, 0);
        if (showCrit) sound("crit", at);
        if (!showHurt) return;
        sound(body == main ? "hurt" : "beast-hurt", at, 1 + Math.max(0, config.boss().hitPitchRise) * (1 - body.progress()));
        fx.burst(at, crit ? 7 : 3, 1 + mob.getWidth(), chips(mob));
    }

    /**
     * With many players, something is hit all the time. What every hit would show or play is only done for the first one
     * in a moment.
     *
     * @return false if this was shown just now
     */
    protected boolean isNews(@NotNull String what) {
        Long last = hitsShown.get(what);
        if (last != null && ticks - last < HIT_SHOW_TICKS) return false;
        hitsShown.put(what, ticks);
        return true;
    }

    private static @Nullable Player playerBehind(@Nullable Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) return shooter;
        return null;
    }

    /** True if a caged player must not be hurt by the boss or its minions right now (ability damage still works). */
    boolean shields(@NotNull Player player) {
        Cage current = cage;
        return !abilityHit && current != null && current.player().equals(player.getUniqueId());
    }

    /** Whether this player's hits count on breakable objects. A caged player usually can't free themselves. */
    boolean canBreakObjects(@NotNull Player player) {
        Cage current = cage;
        return current == null || current.canBreak() || !current.player().equals(player.getUniqueId());
    }

    /** Called by BossListener. */
    void handleInteract(@NotNull Player player, @NotNull Entity entity) {
        if (!ended && canFight(player)) onInteract(player, entity);
    }

    /** One of the boss's minions damaged a player (called by BossListener, on the player's thread). */
    void handleMinionHit(@NotNull Player player) {
        if (!ended) onMinionHit(player);
    }

    /** The boss damaged a player (called by BossListener, on the player's thread). */
    void handleHit(@NotNull Player player, @NotNull Entity damager) {
        if (ended) return;
        if (abilityHit) {
            onAbilityHit(player);
            return;
        }
        BossBody body = bodyOf(damager);
        Mob mob = body == null ? null : body.mob;
        if (mob != null) {
            BossModel model = body.model;
            if (model != null) model.attack();
            sound(body == main ? "attack" : "beast-attack", player.getLocation());
            showHit(mob, player);
        }
        onMeleeHit(player);
    }

    /** The death-messages key for a normal hit by this mob. */
    @NotNull String meleeCause(@NotNull Entity killer) {
        BossBody beast = mount;
        return beast != null && beast.is(killer) ? "beast" : "melee";
    }

    // ---- End ----

    @Override
    public void onEnd(@NotNull EndReason reason) {
        ScheduledTask task = bossTask;
        if (task != null) task.cancel();
        for (BossBody body : bodies) body.hud.hideAll();
        scoreboard.clear();
        synchronized (chunkLock) {
            ended = true;
            if (heldChunk != null) releaseChunk(heldChunk);
            heldChunk = null;
        }
        cage = null;
        ScheduledTask rising = risingTask;
        risingTask = null;
        if (rising != null) rising.cancel();

        BossAbility current = active;
        active = null;
        onFightOver();
        boolean died = reason == EndReason.COMPLETED && defeated;
        for (BossBody body : bodies) {
            Mob mob = body.mob;
            if (mob == null || body.buried) continue;
            BossModel model = body.model;
            module.untrack(mob);
            boolean runsAbility = mob == boss;
            // onEnd may run on another region's thread, so touch the boss on its own.
            Runnable finish = () -> {
                if (current != null && runsAbility) safeCancel(current);
                if (model != null && !(died && mob.isValid())) model.close();
                if (!mob.isValid()) return;
                mob.setGlowing(false);
                mob.setAI(true);
                if (died) {
                    die(mob);
                    return;
                }
                if (reason == EndReason.TIMEOUT) {
                    Location middle = mob.getLocation().add(0, mob.getHeight() * 0.5, 0);
                    sounds.play("roar", middle, null, 1);
                    fx.puff(middle, 14, mob.getHeight() * 0.7, 1.1f, Look.of(Material.WHITE_CONCRETE_POWDER), Look.of(Material.LIGHT_GRAY_CONCRETE_POWDER));
                }
                mob.remove();
            };
            if (!plugin.isEnabled()) {
                if (model != null) model.close();
                mob.remove();
                continue;
            }
            Runnable gone = () -> {
                if (model != null) model.close();
            };
            if (mob.getScheduler().run(plugin, t -> finish.run(), gone) == null) gone.run();
        }
        removeSpawned();

        List<BossRewardService.Ranked> ranked = ranked();
        if (died) announceAndReward(ranked);
        // Only puts it in a queue, the database is written on another thread.
        if (main.mob != null) module.fightEnded(died, reason == EndReason.TIMEOUT, ranked);
        damagers.clear();
    }

    private void die(@NotNull Mob mob) {
        BossBody body = bodyOf(mob);
        BossModel model = body == null ? null : body.model;
        if (!mob.isValid()) {
            if (model != null) model.close();
            return;
        }
        if (model != null) {
            models.remove(model);
            model.die();
        }
        sound(body == main ? "death" : "beast-death", mob.getLocation());
        onDeathEffect(mob);
        mob.customName(null); // no "Named entity died" line in the console
        mob.setHealth(0); // death animation. BossListener clears the drops.
    }

    private void removeSpawned() {
        List<Entity> all = new ArrayList<>(spawned);
        all.addAll(minions);
        spawned.clear();
        minions.clear();
        if (!plugin.isEnabled()) {
            for (BossModel model : minionModels.values()) model.close(); // their tasks don't run anymore
            minionModels.clear();
        }
        for (Entity entity : all) {
            if (!plugin.isEnabled()) entity.remove();
            else entity.getScheduler().run(plugin, t -> entity.remove(), null);
        }
    }

    private void announceAndReward(@NotNull List<BossRewardService.Ranked> ranked) {
        broadcastLines(config.messages().killed, spawnTags());

        List<BossRewardService.Ranked> top = ranked.subList(0, Math.min(3, ranked.size()));
        for (int i = 0; i < top.size(); i++) {
            BossRewardService.Ranked r = top.get(i);
            MessageService.broadcast(config.messages().winnerLine,
                    Placeholder.unparsed("place", String.valueOf(i + 1)),
                    Placeholder.unparsed("player", r.name()),
                    Placeholder.unparsed("damage", format(r.damage())));
        }
        rewards.give(config, List.copyOf(top));
    }

    private void stop(@NotNull EndReason reason) {
        MiniEventsAPI.getManager().stopEvent(instanceId, reason);
    }

    // ---- Helpers ----

    private void broadcastLines(@Nullable List<String> lines, @NotNull TagResolver resolver) {
        if (lines == null) return;
        for (String line : lines) MessageService.broadcast(line, resolver);
    }

    private @NotNull TagResolver spawnTags() {
        return TagResolver.resolver(
                Placeholder.parsed("boss", config.boss().name),
                Placeholder.unparsed("spawn", spawnName),
                Placeholder.unparsed("world", spawn.getWorld().getName()),
                Placeholder.unparsed("x", String.valueOf(spawn.getBlockX())),
                Placeholder.unparsed("y", String.valueOf(spawn.getBlockY())),
                Placeholder.unparsed("z", String.valueOf(spawn.getBlockZ())));
    }

    protected static @NotNull String format(double value) {
        return String.valueOf((long) Math.ceil(Math.max(0, value)));
    }

    private static @NotNull String formatTime(int seconds) {
        int left = Math.max(0, seconds), rest = left % 60;
        return left / 60 + (rest < 10 ? ":0" : ":") + rest;
    }

    private static final class Damager {
        final String name;
        volatile double damage; // written under damageLock, read by the boss bars and placeholders

        Damager(String name) {
            this.name = name;
        }
    }
}
