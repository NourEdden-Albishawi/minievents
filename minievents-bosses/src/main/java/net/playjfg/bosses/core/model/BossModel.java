package net.playjfg.bosses.core.model;

import net.kyori.adventure.text.Component;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The 3D body of a boss, for players who use the resource pack. The real mob keeps fighting as always: these
 * players just don't see it, and see item displays that follow it instead. Everyone else sees the normal mob.
 *
 * These players' games don't know the real mob, so they can't click on it. ModelHitListener works out from their
 * swings whether they hit it, with the shape the model has at that moment ({@link #hit}).
 *
 * The parts' entities don't move with it. They stay high above, and their poses say how far below that they show. So
 * everyone is sent one packet for each part, and not a second one to move it. Why above the world: the game only draws
 * an entity if it has seen the place where that stands. Up there it draws everything.
 *
 * Nothing is spawned while no one with the pack is near. Everything runs on the boss's thread.
 */
public final class BossModel {

    private static final int VIEWER_CHECK_TICKS = 10;
    private static final int RESYNC_TICKS = 20;
    private static final double VIEW_RANGE = 128;
    /** So far from its parts, seen from above, it gets new ones. Players farther away than their view distance don't see them. */
    private static final double MAX_AWAY = 32;
    /** At least so far above it. Some mods hide what's behind walls and roofs, but only up to 128 blocks away. */
    private static final double HIGH_ABOVE = 160;
    /** Nobody sees it when a part moves or turns less than this, in blocks and as 1 - cos of half the angle. */
    private static final float SAME_PLACE = 0.004f, SAME_TURN = 3e-6f;
    /**
     * Parts glide straight to their next place, so when the body turns, they cut the corner. When it's off by more degrees
     * than this, it's updated at once and not at the next usual time, and it never turns more than MAX_TURN in one update.
     */
    private static final float QUICK_TURN = 20, MAX_TURN = 45;
    /** Keep the parts a little while after the last viewer left. */
    private static final int IDLE_CHECKS = 10;
    private static final int HURT_TICKS = 4;
    private static final int HURT_PAUSE_TICKS = 10;
    private static final float MAX_LOOK = 55;
    private static final float MAX_RIDER_TURN = 100;
    /** How long a rider who dies in the saddle takes to reach the ground. */
    private static final int DROP_TICKS = 10;
    /** After the death clip the body lies there for a moment. Then it crumbles, one part per tick, each fading this long. */
    private static final int LIE_TICKS = 12;
    private static final int VANISH_TICKS = 8;

    /** Every model there is. Reading one takes too long to do it in the middle of a fight. */
    private static final List<String> MODELS = List.of("titan", "fighter_slave", "frost_warden", "frozen_guard",
            "blood_reaver", "blood_thrall", "beastmaster", "war_beast", "war_wolf");
    /** Shared by all mobs with the same model. A rig never changes once it's read. */
    private static final Map<String, Rig> RIGS = new ConcurrentHashMap<>();

    private static final Color NORMAL = Color.WHITE;
    private static final Color HURT = Color.fromRGB(0xFF7A6E);

    /** This server doesn't show players what's high above them, so all parts have to move with the model. */
    private static volatile boolean heightIsLimited;

    private final BossFight fight;
    private final Mob mob;
    private final String id;
    private final Rig rig;
    private final Animator animator;
    private final float scale;
    private final Predicate<Player> usesPack;

    private final List<ItemDisplay> parts = new ArrayList<>();
    /** Where the parts' entities are, and whether that's above the world. */
    private @Nullable Location anchor;
    private boolean above;
    /** Checks in a row where nobody was shown the parts up there, or -1 once it's clear that it works. */
    private int unseenChecks;
    private @Nullable TextDisplay name;
    private @Nullable Component shownName;
    private float nameHeight;
    /** Where the model is, where its parts are and how they're turned right now, so nothing is sent again when it didn't change. */
    private @Nullable Location shownAt;
    private Shown[] shown = {};
    private boolean shownOutline;
    private int shownLight;
    private float yaw;

    private record Shown(@NotNull Vector3f at, @NotNull Quaternionf turn, float size) {}

    private record Look(@NotNull String bone, @NotNull Color body, @NotNull Color glow) {}

    /** Items made so far. He flashes red on every hit, so the same few are needed again and again. */
    private final Map<Look, ItemStack> looks = new HashMap<>();

    private volatile Color glow;
    private Color shownBody = NORMAL;
    private Color shownGlow;
    private int age;
    private int updatedAt;
    private int movedAt;
    private int emptyChecks;
    private volatile boolean hurt;
    private int hurtLeft;
    private int hurtPause;
    private @Nullable Location last;
    private volatile boolean closed;
    private final HitTrail trail;

    private record Request(@Nullable String play, @Nullable String stop, int hitTicks) {}

    /** Hits land on the player's thread, so animations are asked for here and started on the boss's. */
    private final Queue<Request> requests = new ConcurrentLinkedQueue<>();
    private final AtomicInteger attacked = new AtomicInteger();

    private BossModel(@NotNull BossFight fight, @NotNull Mob mob, @NotNull String id, @NotNull Rig rig, double scale,
                      @NotNull Color glow, @NotNull Predicate<Player> usesPack) {
        this.fight = fight;
        this.mob = mob;
        this.id = id;
        this.rig = rig;
        this.animator = new Animator(rig);
        this.scale = (float) scale;
        this.glow = glow;
        this.shownGlow = glow;
        this.usesPack = usesPack;
        this.trail = new HitTrail(rig, MobShapes.of(mob.getType()), this.scale);
    }

    /** @return null if the plugin has no model with this id */
    public static @Nullable BossModel create(@NotNull BossFight fight, @NotNull Mob mob, @NotNull String id, double scale,
                                             @NotNull Color glow, @NotNull Predicate<Player> usesPack) {
        Rig rig = rig(fight.plugin(), id);
        return rig == null ? null : new BossModel(fight, mob, id, rig, scale, glow, usesPack);
    }

    /** Reads all models ahead of time. Any thread. */
    public static void preload(@NotNull Plugin plugin) {
        for (String id : MODELS) rig(plugin, id);
    }

    private static @Nullable Rig rig(@NotNull Plugin plugin, @NotNull String id) {
        Rig known = RIGS.get(id);
        if (known != null) return known;
        try (InputStream file = plugin.getResource("models/" + id + ".rig")) {
            if (file == null) return null;
            Rig rig = Rig.read(new InputStreamReader(file, StandardCharsets.UTF_8));
            RIGS.put(id, rig);
            return rig;
        } catch (IOException ex) {
            plugin.getLogger().warning("Boss model " + id + " can't be used: " + ex.getMessage());
            return null;
        }
    }

    // ---- From the fight ----

    /** @param hitTicks when the attack lands, or 0 to play it as drawn. Any thread. */
    public void play(@NotNull String clip, int hitTicks) {
        requests.add(new Request(clip, null, hitTicks));
    }

    /** A normal hit. The model takes turns with its different ones. Any thread. */
    public void attack() {
        List<String> attacks = rig.attacks();
        if (!attacks.isEmpty()) play(attacks.get(Math.floorMod(attacked.getAndIncrement(), attacks.size())), 0);
    }

    /** Ends a clip that would otherwise go on. Any thread. */
    public void stop(@NotNull String clip) {
        requests.add(new Request(null, clip, 0));
    }

    /** Flashes red. Any thread. */
    public void hurt() {
        hurt = true;
    }

    /** The color of the glowing parts from now on. */
    public void setGlow(@NotNull Color color) {
        glow = color;
    }

    public @NotNull Mob mob() {
        return mob;
    }

    /** What its sounds come from, for players who see the model, or null if it isn't there. Of all entities, only the name moves with it. */
    public @Nullable Entity voice() {
        return here(name) ? name : null;
    }

    /** How many steps it has made so far. */
    public int steps() {
        return animator.steps();
    }

    /**
     * How far along a line a player hits what they see of it. On the boss's thread.
     *
     * @param ago    how many ticks ago, because players see everything a little late
     * @param model  whether this player sees the 3D model or the normal mob
     * @param way    where the line goes, one block long
     * @param margin how many blocks around it still count
     * @return in blocks, or infinity for a miss
     */
    public double hit(int ago, boolean model, @NotNull Vector from, @NotNull Vector way, double most, double margin) {
        return trail.hit(age - ago, model, from.getX(), from.getY(), from.getZ(), way.getX(), way.getY(), way.getZ(), most, margin);
    }

    /** Every tick while the boss lives. */
    public void tick() {
        if (closed || !mob.isValid()) return;
        age++;
        if (hurtPause > 0) hurtPause--;
        if (hurtLeft > 0) hurtLeft--;
        if (hurt) {
            hurt = false;
            if (hurtPause == 0) {
                hurtLeft = HURT_TICKS;
                hurtPause = HURT_PAUSE_TICKS;
            }
        }
        // It was teleported onto another thread: leave the old parts behind and make new ones here.
        boolean check = age % VIEWER_CHECK_TICKS == 1;
        if (!parts.isEmpty() && !(here(name) && (check ? partsHere() : here(parts.getFirst())))) discard();
        if (check) updateViewers();
        int ticks = age - updatedAt;
        float turn = Location.normalizeYaw(bodyYaw() - yaw);
        boolean quick = Math.abs(turn) > QUICK_TURN;
        if (ticks < fight.modelTicks() && !quick) return;
        updatedAt = age;

        Location at = mob.getLocation();
        float moved = 0;
        if (last != null && last.getWorld().equals(at.getWorld())) {
            moved = (float) Math.hypot(at.getX() - last.getX(), at.getZ() - last.getZ()) / Math.max(0.1f, scale);
        }
        boolean jumped = last == null || moved > ticks; // a teleport, not a step
        last = at.clone();
        yaw = Location.normalizeYaw(yaw + (jumped ? turn : Math.clamp(turn, -MAX_TURN, MAX_TURN)));
        at.setYaw(yaw);
        at.setPitch(0);
        animator.setRiding(mob.isInsideVehicle());
        startRequested();
        float[] look = look(at);
        Rig.Pose pose = animator.step(ticks, jumped ? 0 : moved, look[0], look[1]);
        boolean hidden = mob.isInvisible();
        if (parts.isEmpty()) {
            remember(at, hidden, null);
            return;
        }
        if (mob.getVehicle() instanceof Mob beast && Bukkit.isOwnedByCurrentRegion(beast)) {
            BossModel mount = fight.modelFor(beast);
            if (mount != null) carry(pose, mount, (float) (at.getY() - beast.getLocation().getY()));
        }
        remember(at, hidden, pose);
        // One tick more than the time between updates, so a late packet doesn't make it stutter. In a quick turn it has to be there in time.
        int glide = !quick ? fight.modelTicks() + 1 : Math.abs(turn) > MAX_TURN ? 1 : Math.min(ticks, fight.modelTicks());
        show(pose, at, glide, jumped, hidden);
    }

    private void remember(@NotNull Location at, boolean hidden, @Nullable Rig.Pose pose) {
        trail.add(age, at.getX(), at.getY(), at.getZ(), at.getYaw(), !hidden, pose);
    }

    /**
     * Takes the rider along with the back of his mount, or he would stay in the air when it rears up.
     *
     * @param height how far above the mount's feet he sits
     */
    private void carry(@NotNull Rig.Pose pose, @NotNull BossModel mount, float height) {
        Rig.Pose back = mount.animator.pose();
        Quaternionf turn = back.turn[0];
        Vector3f saddle = new Vector3f(0, height * 16 / mount.scale, 0); // in the mount's pixels, while it stands still
        Vector3f moved = new Vector3f(saddle).sub(mount.rig.bones().getFirst().pivot()).rotate(turn).add(back.at[0])
                .sub(saddle).mul(mount.scale / scale);
        for (int i = 0; i < pose.at.length; i++) {
            pose.at[i].rotate(turn).add(moved);
            pose.turn[i].premul(turn);
        }
    }

    private void startRequested() {
        Request request;
        while ((request = requests.poll()) != null) {
            if (request.play != null) animator.play(request.play, request.hitTicks);
            if (request.stop != null) animator.stop(request.stop);
        }
    }

    /** A rider sits the way his mount faces. */
    private float bodyYaw() {
        if (!(mob.getVehicle() instanceof Mob mount) || !Bukkit.isOwnedByCurrentRegion(mount)) return mob.getBodyYaw();
        BossModel model = fight.modelFor(mount);
        return model != null && model.last != null ? model.yaw : mount.getBodyYaw();
    }

    /** How far the head turns towards the target: left and up are positive. */
    private float @NotNull [] look(@NotNull Location body) {
        boolean rides = mob.getVehicle() instanceof Mob mount && Bukkit.isOwnedByCurrentRegion(mount);
        LivingEntity target = rides ? ((Mob) mob.getVehicle()).getTarget() : mob.getTarget();
        float most = rides ? MAX_RIDER_TURN : MAX_LOOK;
        if (target == null || !Bukkit.isOwnedByCurrentRegion(target) || !target.getWorld().equals(body.getWorld())) return new float[]{0, 0};
        Location to = target.getEyeLocation();
        double dx = to.getX() - body.getX(), dz = to.getZ() - body.getZ(), dy = to.getY() - (body.getY() + mob.getHeight() * 0.9);
        double yaw = Math.toDegrees(Math.atan2(-dx, dz)) - body.getYaw();
        yaw = ((yaw + 180) % 360 + 360) % 360 - 180;
        double pitch = Math.toDegrees(Math.atan2(dy, Math.max(0.5, Math.hypot(dx, dz))));
        return new float[]{(float) Math.clamp(-yaw, -most, most), (float) Math.clamp(pitch, -MAX_LOOK, MAX_LOOK)};
    }

    // ---- Parts ----

    private static boolean here(@Nullable Entity entity) {
        return entity != null && Bukkit.isOwnedByCurrentRegion(entity) && entity.isValid();
    }

    private boolean partsHere() {
        for (ItemDisplay part : parts) {
            if (!here(part) || anchor == null || part.getLocation().distanceSquared(anchor) > 1) return false;
        }
        return !parts.isEmpty();
    }

    private void spawnParts() {
        Location at = mob.getLocation();
        World world = at.getWorld();
        at.setYaw(0); // it turns with its poses
        at.setPitch(0);
        above = !heightIsLimited && fight.fewerModelPackets();
        unseenChecks = 0;
        Location stand = at.clone();
        if (above) stand.setY(Math.max(world.getMaxHeight(), at.getY() + HIGH_ABOVE) + 0.5);
        anchor = stand;
        // They have to be seen from down here, even by someone whose settings halve this.
        float range = above ? (float) (2 * (stand.getY() - world.getMinHeight() + VIEW_RANGE + MAX_AWAY) / 64) : 2;
        shownBody = NORMAL;
        shownGlow = glow;
        shownAt = null;
        shown = new Shown[rig.bones().size()];
        shownOutline = false;
        shownLight = -1;
        for (Rig.Bone bone : rig.bones()) {
            parts.add(spawn(stand, ItemDisplay.class, part -> {
                part.setItemStack(look(bone.name(), shownBody, shownGlow));
                part.setViewRange(range);
                // Not visible until its first pose, or all parts would show in one heap.
                part.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(), new Quaternionf()));
            }));
        }
        if (name != null) return;
        nameHeight = nameHeight();
        shownName = null;
        name = spawn(at, TextDisplay.class, text -> {
            text.setBillboard(Display.Billboard.CENTER);
            text.setBackgroundColor(Color.fromARGB(0));
            text.setShadowed(true);
            text.setTransformation(nameAt(nameHeight));
            text.setViewRange(2);
        });
    }

    /** It has gone too far away from its parts. The old ones stay for a moment, until everyone sees the new ones. */
    private void renewParts() {
        for (ItemDisplay part : parts) part.getScheduler().runDelayed(fight.plugin(), t -> part.remove(), null, 2);
        parts.clear();
        spawnParts();
        updateViewers();
    }

    /** Above the head. With a rider, just below his name, or it would be inside him. */
    private float nameHeight() {
        for (Entity rider : mob.getPassengers()) {
            if (rider instanceof Mob && Bukkit.isOwnedByCurrentRegion(rider)) return (float) (rider.getY() - mob.getY() + rider.getHeight() + 0.15);
        }
        return (float) mob.getHeight() + 0.5f;
    }

    private static @NotNull Transformation nameAt(float height) {
        return new Transformation(new Vector3f(0, height, 0), new Quaternionf(), new Vector3f(1.2f), new Quaternionf());
    }

    private <T extends Entity> @NotNull T spawn(@NotNull Location at, @NotNull Class<T> type, @NotNull Consumer<T> setup) {
        return at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false); // only for players with the pack, see updateViewers
            entity.getPersistentDataContainer().set(BossFight.SPAWNED_TAG, PersistentDataType.STRING, fight.getTypeId());
            setup.accept(entity);
        });
    }

    private @NotNull ItemStack look(@NotNull String bone, @NotNull Color body, @NotNull Color glow) {
        return looks.computeIfAbsent(new Look(bone, body, glow), this::makeLook);
    }

    private @NotNull ItemStack makeLook(@NotNull Look look) {
        ItemStack stack = new ItemStack(Material.PAPER);
        stack.editMeta(meta -> {
            meta.setItemModel(new NamespacedKey("jfg", "boss/" + id + "/" + look.bone));
            CustomModelDataComponent colors = meta.getCustomModelDataComponent();
            colors.setColors(List.of(look.body, look.glow));
            meta.setCustomModelDataComponent(colors);
        });
        return stack;
    }

    /** Moves everything to the boss, in this pose. */
    private void show(@NotNull Rig.Pose pose, @NotNull Location at, int glide, boolean jumped, boolean hidden) {
        if (above && anchor != null && Math.hypot(at.getX() - anchor.getX(), at.getZ() - anchor.getZ()) > MAX_AWAY) renewParts();
        // Standing still, everything is already there. Now and then it's moved anyway, in case something else moved it.
        boolean move = jumped || shownAt == null || shownAt.distanceSquared(at) > SAME_PLACE * SAME_PLACE || age - movedAt >= RESYNC_TICKS;
        Location stand = at.clone();
        stand.setYaw(0);
        if (move) {
            movedAt = age;
            shownAt = stand;
            if (!above) {
                anchor = stand;
                for (ItemDisplay part : parts) follow(part, stand, glide);
            }
        }
        boolean outlined = mob.isGlowing() && !hidden;
        if (outlined != shownOutline) {
            shownOutline = outlined;
            for (ItemDisplay part : parts) part.setGlowing(outlined);
        }
        if (above) light(at);
        pose(pose, at, jumped && above ? 0 : glide, hidden);

        TextDisplay text = name;
        if (text == null) return;
        if (move) follow(text, stand, glide);
        float height = nameHeight();
        if (Math.abs(height - nameHeight) > 0.05f) {
            nameHeight = height;
            text.setTransformation(nameAt(height));
        }
        Component wanted = mob.isCustomNameVisible() && !hidden ? mob.customName() : null;
        if (wanted == null) wanted = Component.empty();
        if (!wanted.equals(shownName)) {
            shownName = wanted;
            text.text(wanted);
        }
    }

    private static void follow(@NotNull Display display, @NotNull Location to, int glide) {
        display.setTeleportDuration(glide); // from the next one on, this one is sent first
        display.teleportAsync(to); // Folia doesn't allow plain teleport
    }

    /** As bright as it is where the model stands. The parts themselves are up in the daylight. */
    private void light(@NotNull Location at) {
        Block feet = at.getBlock(), eyes = feet.getRelative(0, (int) Math.max(1, mob.getEyeHeight()), 0);
        int block = Math.max(feet.getLightFromBlocks(), eyes.getLightFromBlocks()), sky = Math.max(feet.getLightFromSky(), eyes.getLightFromSky());
        int light = block * 16 + sky;
        if (light == shownLight) return;
        shownLight = light;
        Display.Brightness brightness = new Display.Brightness(block, sky);
        for (ItemDisplay part : parts) part.setBrightness(brightness);
    }

    /**
     * Sends how the parts stand. Only those that have moved.
     *
     * @param at    where the model stands and faces
     * @param glide how many ticks they take to get there
     */
    private void pose(@NotNull Rig.Pose pose, @NotNull Location at, int glide, boolean hidden) {
        Location stand = anchor;
        if (stand == null) return;
        Color body = hurtLeft > 0 ? HURT : NORMAL;
        boolean repaint = !body.equals(shownBody) || !glow.equals(shownGlow);
        shownBody = body;
        shownGlow = glow;
        float unit = scale / 16;
        Vector3f feet = new Vector3f((float) (at.getX() - stand.getX()), (float) (at.getY() - stand.getY()), (float) (at.getZ() - stand.getZ()));
        Vector3f there = new Vector3f();
        Quaternionf facing = new Quaternionf().rotationY((float) Math.toRadians(-at.getYaw())), angle = new Quaternionf();

        for (int i = 0; i < parts.size(); i++) {
            ItemDisplay part = parts.get(i);
            if (repaint) part.setItemStack(look(rig.bones().get(i).name(), body, glow));
            float size = hidden || pose.size[i] < 0.01f ? 0 : pose.size[i] * scale;
            Shown now = shown[i];
            boolean gone = now == null || now.size == 0;
            if (gone && size == 0) continue; // nobody can see where it is
            // The game turns items on displays around, so the model's front (-z) looks where the entity looks (+z).
            // Positions and angles have to be turned with it.
            Vector3f pixel = pose.at[i];
            Quaternionf turn = pose.turn[i];
            facing.transform(there.set(-pixel.x, pixel.y, -pixel.z).mul(unit)).add(feet);
            angle.set(facing).mul(-turn.x, turn.y, -turn.z, turn.w);
            if (!gone && Math.abs(now.size - size) < SAME_PLACE && now.at.distanceSquared(there) < SAME_PLACE * SAME_PLACE
                    && Math.abs(now.turn.dot(angle)) > 1 - SAME_TURN) continue;
            shown[i] = new Shown(new Vector3f(there), new Quaternionf(angle), size);
            move(part, there, angle, size, gone || hidden ? 0 : glide);
        }
    }

    private static void move(@NotNull ItemDisplay part, @NotNull Vector3f at, @NotNull Quaternionf turn, float size, int glide) {
        part.setInterpolationDelay(0);
        part.setInterpolationDuration(glide);
        part.setTransformation(new Transformation(new Vector3f(at), new Quaternionf(turn), new Vector3f(size), new Quaternionf()));
    }

    // ---- Who sees what ----

    /** Players with the pack see the parts and not the mob. Everyone else the other way around. */
    private void updateViewers() {
        List<Player> with = new ArrayList<>(), without = new ArrayList<>();
        for (Player player : fight.playersNear(mob.getLocation(), VIEW_RANGE)) {
            if (Bukkit.isOwnedByCurrentRegion(player)) (usesPack.test(player) ? with : without).add(player);
        }
        if (above && unseenChecks >= 0 && !parts.isEmpty()) checkHeight(with);
        if (with.isEmpty()) {
            if (!parts.isEmpty() && ++emptyChecks >= IDLE_CHECKS) discard();
        } else {
            emptyChecks = 0;
            if (parts.isEmpty()) spawnParts();
        }
        List<Entity> all = all();
        // They're always shown and hidden together, so it's enough to look at one of them.
        Entity one = parts.isEmpty() ? null : parts.getFirst();
        for (Player player : with) {
            if (one != null && !player.canSee(one)) {
                for (Entity part : all) player.showEntity(fight.plugin(), part);
            }
            if (player.canSee(mob)) player.hideEntity(fight.plugin(), mob);
            for (Entity look : fight.vanillaLook()) {
                if (player.canSee(look)) player.hideEntity(fight.plugin(), look);
            }
        }
        for (Player player : without) {
            if (one != null && player.canSee(one)) {
                for (Entity part : all) player.hideEntity(fight.plugin(), part);
            }
            if (!player.canSee(mob)) player.showEntity(fight.plugin(), mob);
            for (Entity look : fight.vanillaLook()) {
                if (!player.canSee(look)) player.showEntity(fight.plugin(), look);
            }
        }
    }

    /**
     * Paper can hide what's far above or below a player (tracking-range-y). Then nobody would see the parts up there, so
     * from now on all models have them down here.
     */
    private void checkHeight(@NotNull List<Player> with) {
        Location at = mob.getLocation();
        boolean near = false;
        for (Player player : with) near |= player.canSee(parts.getFirst()) && player.getLocation().distanceSquared(at) < 24 * 24;
        if (!near) return;
        if (!parts.getFirst().getTrackedBy().isEmpty()) {
            unseenChecks = -1;
        } else if (++unseenChecks >= 3) { // someone who has just arrived may need a moment
            heightIsLimited = true;
            discard();
        }
    }

    private @NotNull List<Entity> all() {
        List<Entity> all = new ArrayList<>(parts);
        if (name != null) all.add(name);
        return all;
    }

    // ---- End ----

    private void discard() {
        for (Entity part : all()) remove(part);
        parts.clear();
        name = null;
        emptyChecks = 0;
    }

    private void remove(@NotNull Entity part) {
        if (!fight.plugin().isEnabled()) part.remove();
        else part.getScheduler().run(fight.plugin(), t -> part.remove(), null);
    }

    /** The boss is gone without dying. Does nothing if it already died: the parts clean up after the death clip. */
    public void close() {
        if (closed) return;
        closed = true;
        discard();
    }

    /** The boss died here: plays the death clip without it, then cleans up. */
    public void die() {
        if (closed) return;
        closed = true;
        Rig.Clip clip = rig.clip("death");
        if (clip == null || last == null || !partsHere() || !fight.plugin().isEnabled()) {
            discard();
            return;
        }
        if (name != null) remove(name);
        name = null;
        hurtLeft = 0;
        glow = Color.fromRGB(0x2B333C); // the light goes out
        Location at = last.clone();
        at.setYaw(yaw);
        double from = at.getY(), drop = 0;
        if (animator.isRiding()) { // his mount carried him, so he has to come down first
            animator.setRiding(false);
            Location ground = Ground.at(at, 0, 8);
            if (ground != null) drop = from - ground.getY();
        }
        animator.play("death", 0);

        int still = (int) clip.length() + LIE_TICKS, every = fight.modelTicks();
        int[] ticks = {0};
        double down = drop;
        var task = parts.getFirst().getScheduler().runAtFixedRate(fight.plugin(), t -> {
            ticks[0] += every;
            int crumbling = ticks[0] - still;
            if (crumbling > parts.size() + VANISH_TICKS || !partsHere()) {
                t.cancel();
                discard();
                return;
            }
            at.setY(from - down * Math.min(1, (double) ticks[0] / DROP_TICKS));
            if (crumbling <= 0) pose(animator.step(every, 0, 0, 0), at, every + 1, false);
            // The last ones in the list are arms, legs and weapons. The middle of the body goes last.
            else for (int i = 0; i < every; i++) vanish(parts.size() - crumbling + i);
        }, this::discard, every, every);
        if (task == null) discard();
    }

    /** One part of the dead body turns away, sinks and shrinks to nothing. */
    private void vanish(int index) {
        if (index < 0 || index >= parts.size() || shown[index] == null) return;
        Shown now = shown[index];
        move(parts.get(index), new Vector3f(now.at).sub(0, 0.12f * scale, 0), new Quaternionf(now.turn).rotateLocalY(1.4f), 0, VANISH_TICKS);
    }
}
