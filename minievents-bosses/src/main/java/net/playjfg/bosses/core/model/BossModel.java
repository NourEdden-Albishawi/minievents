package net.playjfg.bosses.core.model;

import net.kyori.adventure.text.Component;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Fx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;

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
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The 3D body of a boss, for players who use the resource pack. The real mob keeps fighting as always: these
 * players just don't see it, and see item displays that follow it instead. Everyone else sees the normal mob.
 *
 * These players' games don't know the real mob, so they can't click on it. ModelHitListener works out from their
 * swings whether they hit it. Arrows and explosions are the server's business and hit the real mob anyway.
 *
 * Nothing is spawned while no one with the pack is near. Everything runs on the boss's thread.
 */
public final class BossModel {

    private static final int UPDATE_TICKS = 2;
    /** One tick more than the time between updates, so a late packet doesn't make it stutter. */
    private static final int SMOOTH_TICKS = UPDATE_TICKS + 1;
    private static final int VIEWER_CHECK_TICKS = 10;
    private static final int RESYNC_TICKS = 20;
    private static final double VIEW_RANGE = 128;
    /** Keep the parts a little while after the last viewer left. */
    private static final int IDLE_CHECKS = 10;
    private static final int HURT_TICKS = 4;
    private static final int HURT_PAUSE_TICKS = 10;
    private static final float MAX_LOOK = 55;
    private static final float MAX_RIDER_TURN = 100;
    /** How long a rider who dies in the saddle takes to reach the ground. */
    private static final int DROP_TICKS = 10;

    /** Every model there is. Reading one takes too long to do it in the middle of a fight. */
    private static final List<String> MODELS = List.of("titan", "fighter_slave", "frost_warden", "frozen_guard",
            "blood_reaver", "blood_thrall", "beastmaster", "war_beast", "war_wolf");
    /** Shared by all mobs with the same model. A rig never changes once it's read. */
    private static final Map<String, Rig> RIGS = new ConcurrentHashMap<>();

    private static final Color NORMAL = Color.WHITE;
    private static final Color HURT = Color.fromRGB(0xFF7A6E);

    private final BossFight fight;
    private final Mob mob;
    private final String id;
    private final Rig rig;
    private final Animator animator;
    private final float scale;
    private final Predicate<Player> usesPack;

    private final List<ItemDisplay> parts = new ArrayList<>();
    private @Nullable TextDisplay name;
    private @Nullable Component shownName;
    private float nameHeight;
    /** Where the parts are and how they're turned right now, so nothing is sent again when it didn't change. */
    private @Nullable Location shownAt;
    private Transformation[] shownPose = {};

    private record Look(@NotNull String bone, @NotNull Color body, @NotNull Color glow) {}

    /** Items made so far. He flashes red on every hit, so the same few are needed again and again. */
    private final Map<Look, ItemStack> looks = new HashMap<>();

    private volatile Color glow;
    private Color shownBody = NORMAL;
    private Color shownGlow;
    private int age;
    private int emptyChecks;
    private boolean fresh;
    private volatile boolean hurt;
    private int hurtLeft;
    private int hurtPause;
    private @Nullable Location last;
    private volatile boolean closed;

    private record Request(@Nullable String play, @Nullable String stop, int hitTicks) {}

    /** Hits land on the player's thread, so animations are asked for here and started on the boss's. */
    private final Queue<Request> requests = new ConcurrentLinkedQueue<>();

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
        if (!parts.isEmpty() && !(partsHere() && here(name))) discard();
        if (age % VIEWER_CHECK_TICKS == 1) updateViewers();
        if (age % UPDATE_TICKS != 0) return;

        Location at = mob.getLocation();
        float moved = 0;
        if (last != null && last.getWorld().equals(at.getWorld())) {
            moved = (float) Math.hypot(at.getX() - last.getX(), at.getZ() - last.getZ()) / Math.max(0.1f, scale);
        }
        boolean jumped = moved > 2; // a teleport, not a step
        last = at.clone();
        at.setYaw(bodyYaw());
        at.setPitch(0);
        animator.setRiding(mob.isInsideVehicle());
        startRequested();
        float[] look = look(at);
        Rig.Pose pose = animator.step(UPDATE_TICKS, jumped ? 0 : moved, look[0], look[1]);
        if (!parts.isEmpty()) show(pose, at, jumped, mob.isInvisible());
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
        return mob.getVehicle() instanceof Mob mount && Bukkit.isOwnedByCurrentRegion(mount) ? mount.getBodyYaw() : mob.getBodyYaw();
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
            if (!here(part)) return false;
        }
        return !parts.isEmpty();
    }

    private void spawnParts() {
        Location at = mob.getLocation();
        at.setYaw(bodyYaw());
        at.setPitch(0);
        nameHeight = nameHeight();
        shownBody = NORMAL;
        shownGlow = glow;
        shownName = null;
        shownAt = at.clone();
        shownPose = new Transformation[rig.bones().size()];
        fresh = true;
        for (Rig.Bone bone : rig.bones()) {
            parts.add(spawn(at, ItemDisplay.class, part -> {
                part.setItemStack(look(bone.name(), shownBody, shownGlow));
                smooth(part);
                // Not visible until its first pose, or all parts would show in one heap at his feet.
                part.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(), new Quaternionf()));
            }));
        }
        name = spawn(at, TextDisplay.class, text -> {
            text.setBillboard(Display.Billboard.CENTER);
            text.setBackgroundColor(Color.fromARGB(0));
            text.setShadowed(true);
            text.setTransformation(nameAt(nameHeight));
            smooth(text);
        });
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

    private static void smooth(@NotNull Display part) {
        part.setTeleportDuration(SMOOTH_TICKS);
        part.setInterpolationDuration(SMOOTH_TICKS);
        part.setViewRange(2);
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
    private void show(@NotNull Rig.Pose pose, @NotNull Location at, boolean jumped, boolean hidden) {
        boolean outlined = mob.isGlowing() && !hidden;
        // Standing still, they're already there. Now and then they're moved anyway, in case something else moved one.
        boolean move = jumped || !at.equals(shownAt) || age % RESYNC_TICKS == 0;
        shownAt = at.clone();
        for (ItemDisplay part : parts) {
            if (part.isGlowing() != outlined) part.setGlowing(outlined);
            if (!move) continue;
            part.setTeleportDuration(jumped ? 0 : SMOOTH_TICKS);
            part.teleportAsync(at); // Folia doesn't allow plain teleport
        }
        pose(pose, hidden);

        TextDisplay text = name;
        if (text == null) return;
        if (move) {
            text.setTeleportDuration(jumped ? 0 : SMOOTH_TICKS);
            text.teleportAsync(at);
        }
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

    private void pose(@NotNull Rig.Pose pose, boolean hidden) {
        Color body = hurtLeft > 0 ? HURT : NORMAL;
        boolean repaint = !body.equals(shownBody) || !glow.equals(shownGlow);
        shownBody = body;
        shownGlow = glow;
        float unit = scale / 16;

        for (int i = 0; i < parts.size(); i++) {
            ItemDisplay part = parts.get(i);
            if (repaint) part.setItemStack(look(rig.bones().get(i).name(), body, glow));
            // The game turns items on displays around, so the model's front (-z) looks where the entity looks (+z).
            // Positions and angles have to be turned with it.
            Vector3f pixel = pose.at[i];
            Quaternionf turn = pose.turn[i];
            Transformation wanted = new Transformation(
                    new Vector3f(-pixel.x, pixel.y, -pixel.z).mul(unit),
                    new Quaternionf(-turn.x, turn.y, -turn.z, turn.w),
                    new Vector3f(hidden ? 0 : Math.max(0, pose.size[i]) * scale),
                    new Quaternionf());
            if (wanted.equals(shownPose[i])) continue;
            shownPose[i] = wanted;
            part.setInterpolationDelay(0);
            part.setInterpolationDuration(hidden || fresh ? 0 : SMOOTH_TICKS);
            part.setTransformation(wanted);
        }
        fresh = false;
    }

    // ---- Who sees what ----

    /** Players with the pack see the parts and not the mob. Everyone else the other way around. */
    private void updateViewers() {
        List<Player> with = new ArrayList<>(), without = new ArrayList<>();
        for (Player player : mob.getLocation().getNearbyPlayers(VIEW_RANGE)) {
            if (Bukkit.isOwnedByCurrentRegion(player)) (usesPack.test(player) ? with : without).add(player);
        }
        if (with.isEmpty()) {
            if (!parts.isEmpty() && ++emptyChecks >= IDLE_CHECKS) discard();
        } else {
            emptyChecks = 0;
            if (parts.isEmpty()) spawnParts();
        }
        for (Player player : with) {
            for (Entity part : all()) {
                if (!player.canSee(part)) player.showEntity(fight.plugin(), part);
            }
            if (player.canSee(mob)) player.hideEntity(fight.plugin(), mob);
            for (Entity look : fight.vanillaLook()) {
                if (player.canSee(look)) player.hideEntity(fight.plugin(), look);
            }
        }
        for (Player player : without) {
            for (Entity part : all()) {
                if (player.canSee(part)) player.hideEntity(fight.plugin(), part);
            }
            if (!player.canSee(mob)) player.showEntity(fight.plugin(), mob);
            for (Entity look : fight.vanillaLook()) {
                if (!player.canSee(look)) player.showEntity(fight.plugin(), look);
            }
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
        if (clip == null || !partsHere() || !fight.plugin().isEnabled()) {
            discard();
            return;
        }
        if (name != null) remove(name);
        name = null;
        hurtLeft = 0;
        glow = Color.fromRGB(0x2B333C); // the light goes out
        ItemDisplay first = parts.getFirst();
        if (animator.isRiding()) { // his mount carried him, so he has to come down first
            animator.setRiding(false);
            Location ground = Fx.ground(first.getLocation(), 0, 8);
            if (ground != null) {
                ground.setYaw(first.getLocation().getYaw());
                for (ItemDisplay part : parts) {
                    part.setTeleportDuration(DROP_TICKS);
                    part.teleportAsync(ground);
                }
            }
        }
        animator.play("death", 0);

        int end = (int) clip.length() + 20;
        int[] ticks = {0};
        var task = first.getScheduler().runAtFixedRate(fight.plugin(), t -> {
            ticks[0] += UPDATE_TICKS;
            if (ticks[0] > end || !partsHere()) {
                t.cancel();
                discard();
                return;
            }
            pose(animator.step(UPDATE_TICKS, 0, 0, 0), false);
        }, this::discard, UPDATE_TICKS, UPDATE_TICKS);
        if (task == null) discard();
    }
}
