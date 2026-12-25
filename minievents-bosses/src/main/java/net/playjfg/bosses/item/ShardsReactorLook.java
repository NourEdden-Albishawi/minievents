package net.playjfg.bosses.item;

import net.playjfg.bosses.core.model.Rig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.EulerAngle;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What a placed Shards Reactor looks like. The armor stand stays, so clicking and breaking work as always,
 * but it's invisible: only the armor on it shows. Around it, players with the resource pack see a 3D model
 * (models/titan_reactor.rig) and everyone else a simpler one made of blocks. An armor stand is much thinner than both,
 * so a click box as big as the model goes around it. Everything runs on the stand's thread.
 */
final class ShardsReactorLook {

    /** Time between two updates. The ring turns smoothly in between. */
    static final int UPDATE_TICKS = 20;
    private static final double VIEW_RANGE = 48;
    /** Keep the parts a little while after the last player left. */
    private static final int IDLE_CHECKS = 10;
    private static final float QUARTER_TURN = (float) (Math.PI / 2);
    /** The click box, in blocks. */
    private static final float BOX_WIDTH = 1.25f, BOX_HEIGHT = 1.95f;
    private static final String MODEL = "titan_reactor";
    private static final NamespacedKey PART = new NamespacedKey("bosses", "stand_part");

    /** One block of the simple version, in pixels from the stand's feet. Its front is -z, like in the rig files. */
    private record Piece(@NotNull Material block, float x, float y, float z, float w, float h, float d) {}

    private static final List<Piece> BLOCKS = List.of(
            new Piece(Material.POLISHED_DEEPSLATE, -8, 0, -8, 16, 3, 16),
            new Piece(Material.POLISHED_DEEPSLATE, -1.5f, 3, -1.5f, 3, 21.5f, 3),
            new Piece(Material.IRON_BLOCK, -7, 21, -1.2f, 14, 2, 2.4f),
            new Piece(Material.IRON_BLOCK, -2.6f, 24.5f, -2.6f, 5.2f, 5.2f, 5.2f),
            new Piece(Material.POLISHED_DEEPSLATE, -2.5f, 3, 3.8f, 5, 24, 2.2f),
            new Piece(Material.SEA_LANTERN, -3, 17, 5.5f, 6, 6, 2.4f),
            new Piece(Material.SEA_LANTERN, -1.5f, 18, -2.2f, 3, 3, 1));

    private static final class Parts {
        final ArmorStand stand;
        final Location at;
        /** For players with the pack: frame, ring, core, and lights when needed. */
        final Map<String, ItemDisplay> model = new ConcurrentHashMap<>();
        final List<BlockDisplay> blocks = new ArrayList<>();
        final Interaction box;
        int lights = -1;
        int age;
        int idle;

        Parts(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Interaction box) {
            this.stand = stand;
            this.at = at;
            this.box = box;
        }

        @NotNull List<Entity> all() {
            List<Entity> all = new ArrayList<>(model.values());
            all.addAll(blocks);
            all.add(box);
            return all;
        }

        boolean allHere() {
            if (!here(box)) return false;
            for (Entity part : model.values()) {
                if (!here(part)) return false;
            }
            for (Entity part : blocks) {
                if (!here(part)) return false;
            }
            return true;
        }
    }

    private final Plugin plugin;
    private final Predicate<Player> usesPack;
    private final @Nullable Rig rig;
    private final Map<UUID, Parts> shown = new ConcurrentHashMap<>();
    /** By bone name. Only read, never changed. */
    private final Map<String, Vector3f> pivots = new ConcurrentHashMap<>();

    ShardsReactorLook(@NotNull Plugin plugin, @NotNull Predicate<Player> usesPack) {
        this.plugin = plugin;
        this.usesPack = usesPack;
        this.rig = load(plugin);
    }

    private static @Nullable Rig load(@NotNull Plugin plugin) {
        try (InputStream file = plugin.getResource("models/" + MODEL + ".rig")) {
            return file == null ? null : Rig.read(new InputStreamReader(file, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            plugin.getLogger().warning("The Shards Reactor's model can't be used: " + ex.getMessage());
            return null;
        }
    }

    /**
     * Every {@link #UPDATE_TICKS} ticks.
     *
     * @param on     false = a normal armor stand
     * @param lights how full it is, 0 to 4
     */
    void update(@NotNull ArmorStand stand, boolean on, int lights) {
        UUID id = stand.getUniqueId();
        if (!on || rig == null) {
            if (stand.isInvisible()) stand.setInvisible(false);
            forget(id);
            return;
        }
        dress(stand);

        Location at = stand.getLocation();
        at.setPitch(0);
        List<Player> with = new ArrayList<>(), without = new ArrayList<>();
        // The server knows who sees the stand. Searching around it would go through every animal of a farm next to it.
        for (Player player : stand.getTrackedBy()) {
            if (!Bukkit.isOwnedByCurrentRegion(player) || player.getLocation().distanceSquared(at) > VIEW_RANGE * VIEW_RANGE) continue;
            (usesPack.test(player) ? with : without).add(player);
        }
        Parts parts = shown.get(id);
        if (parts != null && !(at.equals(parts.at) && parts.allHere())) {
            forget(id); // pushed, teleported, or another plugin removed something
            parts = null;
        }
        if (with.isEmpty() && without.isEmpty()) {
            if (parts != null && ++parts.idle >= IDLE_CHECKS) forget(id);
            return;
        }
        if (parts == null) {
            clearLeftovers(stand);
            parts = new Parts(stand, at, spawn(stand, at, Interaction.class, box -> {
                box.setInteractionWidth(BOX_WIDTH);
                box.setInteractionHeight(BOX_HEIGHT);
            }));
            shown.put(id, parts);
        }
        parts.idle = 0;
        parts.age++;

        if (!without.isEmpty() && parts.blocks.isEmpty()) {
            for (Piece piece : BLOCKS) parts.blocks.add(block(stand, at, piece));
        }
        if (!with.isEmpty()) updateModel(stand, at, parts, lights);

        for (Player player : with) show(player, parts.model.values(), parts.blocks);
        for (Player player : without) show(player, parts.blocks, parts.model.values());
    }

    /** The stand behind a click box. Null if this is something else, or if its stand is gone. */
    @Nullable ArmorStand standOf(@NotNull Entity box) {
        if (!(box instanceof Interaction)) return null;
        String id = box.getPersistentDataContainer().get(PART, PersistentDataType.STRING);
        Parts parts = id == null ? null : shown.get(UUID.fromString(id));
        return parts != null && here(parts.stand) ? parts.stand : null;
    }

    /** Hides the wooden stand and lets the arms hang straight, where the model's arms are. */
    void dress(@NotNull ArmorStand stand) {
        if (stand.isInvisible() || rig == null) return;
        stand.setInvisible(true);
        stand.setLeftArmPose(EulerAngle.ZERO);
        stand.setRightArmPose(EulerAngle.ZERO);
    }

    private void updateModel(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Parts parts, int lights) {
        part(stand, at, parts, "frame", "frame");
        ItemDisplay ring = part(stand, at, parts, "ring", "ring"), core = part(stand, at, parts, "core", "core");
        // Half a turn per four updates, and a slow heartbeat.
        move(ring, "ring", new Quaternionf().rotationZ(parts.age % 8 * QUARTER_TURN / 2), 1);
        move(core, "core", new Quaternionf(), parts.age % 2 == 0 ? 1.12f : 0.9f);

        if (parts.lights != lights) {
            parts.lights = lights;
            drop(parts, "lights");
        }
        if (lights > 0) part(stand, at, parts, "lights", "lights" + Math.min(4, lights));
    }

    private void drop(@NotNull Parts parts, @NotNull String slot) {
        ItemDisplay old = parts.model.remove(slot);
        if (old != null) remove(old);
    }

    private @NotNull ItemDisplay part(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Parts parts,
                                      @NotNull String slot, @NotNull String bone) {
        ItemDisplay there = parts.model.get(slot);
        if (there != null) return there;
        ItemStack look = new ItemStack(Material.PAPER);
        look.editMeta(meta -> meta.setItemModel(new NamespacedKey("jfg", "boss/" + MODEL + "/" + bone)));
        ItemDisplay part = spawn(stand, at, ItemDisplay.class, display -> {
            display.setVisibleByDefault(false); // only for players with the pack
            display.setItemStack(look);
            display.setTransformation(pose(bone, new Quaternionf(), 1));
        });
        parts.model.put(slot, part);
        return part;
    }

    private void move(@NotNull ItemDisplay part, @NotNull String bone, @NotNull Quaternionf turn, float size) {
        part.setInterpolationDelay(0);
        part.setInterpolationDuration(UPDATE_TICKS);
        part.setTransformation(pose(bone, turn, size));
    }

    /** The game turns items on displays around, so the model's front (-z) looks where the stand looks. */
    private @NotNull Transformation pose(@NotNull String bone, @NotNull Quaternionf turn, float size) {
        Vector3f pivot = pivots.computeIfAbsent(bone, name -> rig == null ? new Vector3f() : rig.bones().get(rig.index(name)).pivot());
        return new Transformation(new Vector3f(-pivot.x, pivot.y, -pivot.z).div(16), turn, new Vector3f(size), new Quaternionf());
    }

    private static @NotNull BlockDisplay block(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Piece piece) {
        return spawn(stand, at, BlockDisplay.class, display -> {
            display.setBlock(piece.block.createBlockData());
            // Blocks aren't turned around like items are, so their place is.
            display.setTransformation(new Transformation(
                    new Vector3f(-piece.x - piece.w, piece.y, -piece.z - piece.d).div(16), new Quaternionf(),
                    new Vector3f(piece.w, piece.h, piece.d).div(16), new Quaternionf()));
        });
    }

    private static <T extends Entity> @NotNull T spawn(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Class<T> type,
                                                       @NotNull Consumer<T> setup) {
        return at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, part -> {
            part.setPersistent(false);
            part.getPersistentDataContainer().set(PART, PersistentDataType.STRING, stand.getUniqueId().toString());
            setup.accept(part);
        });
    }

    private void show(@NotNull Player player, @NotNull Iterable<? extends Entity> yes, @NotNull Iterable<? extends Entity> no) {
        for (Entity part : yes) {
            if (!player.canSee(part)) player.showEntity(plugin, part);
        }
        for (Entity part : no) {
            if (player.canSee(part)) player.hideEntity(plugin, part);
        }
    }

    private static boolean here(@NotNull Entity part) {
        return Bukkit.isOwnedByCurrentRegion(part) && part.isValid();
    }

    /** Parts from before the plugin was reloaded. */
    private void clearLeftovers(@NotNull ArmorStand stand) {
        String id = stand.getUniqueId().toString();
        for (Entity near : stand.getNearbyEntities(1, 1, 1)) {
            if (!(near instanceof Display || near instanceof Interaction)) continue;
            if (id.equals(near.getPersistentDataContainer().get(PART, PersistentDataType.STRING))) remove(near);
        }
    }

    /** The stand is gone or unloaded, or looks normal again. Any thread. */
    void forget(@NotNull UUID stand) {
        Parts parts = shown.remove(stand);
        if (parts != null) parts.all().forEach(this::remove);
    }

    private void remove(@NotNull Entity part) {
        if (plugin.isEnabled()) part.getScheduler().run(plugin, t -> part.remove(), null);
    }
}
