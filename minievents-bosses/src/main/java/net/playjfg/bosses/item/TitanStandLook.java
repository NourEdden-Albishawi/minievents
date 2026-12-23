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
 * What a placed Titan Reactor looks like. The armor stand stays, so clicking, dressing and breaking work as always,
 * but it's invisible: only the armor on it shows. Around it, players with the resource pack see a 3D model
 * (models/titan_reactor.rig) and everyone else a simpler one made of blocks. Everything runs on the stand's thread.
 */
final class TitanStandLook {

    /** Time between two updates. The ring turns smoothly in between. */
    static final int UPDATE_TICKS = 20;
    private static final double VIEW_RANGE = 48;
    /** Keep the parts a little while after the last player left. */
    private static final int IDLE_CHECKS = 10;
    private static final float QUARTER_TURN = (float) (Math.PI / 2);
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
    private static final Piece COOLANT = new Piece(Material.BLUE_ICE, 4, 3, -6.6f, 2.6f, 5, 2.6f);

    private static final class Parts {
        /** For players with the pack: frame, ring, core, and lights or cell when needed. */
        final Map<String, ItemDisplay> model = new ConcurrentHashMap<>();
        final List<BlockDisplay> blocks = new ArrayList<>();
        boolean cooled;
        int lights = -1;
        int age;
        int idle;
        @Nullable Location at;

        @NotNull List<Entity> all() {
            List<Entity> all = new ArrayList<>(model.values());
            all.addAll(blocks);
            return all;
        }
    }

    private final Plugin plugin;
    private final Predicate<Player> usesPack;
    private final @Nullable Rig rig;
    private final Map<UUID, Parts> shown = new ConcurrentHashMap<>();

    TitanStandLook(@NotNull Plugin plugin, @NotNull Predicate<Player> usesPack) {
        this.plugin = plugin;
        this.usesPack = usesPack;
        this.rig = load(plugin);
    }

    private static @Nullable Rig load(@NotNull Plugin plugin) {
        try (InputStream file = plugin.getResource("models/" + MODEL + ".rig")) {
            return file == null ? null : Rig.read(new InputStreamReader(file, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            plugin.getLogger().warning("The Titan Reactor's model can't be used: " + ex.getMessage());
            return null;
        }
    }

    /**
     * Every {@link #UPDATE_TICKS} ticks.
     *
     * @param on     false = a normal armor stand
     * @param cooled has a Coolant Cell
     * @param lights how full it is, 0 to 4
     */
    void update(@NotNull ArmorStand stand, boolean on, boolean cooled, int lights) {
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
        for (Player player : at.getNearbyPlayers(VIEW_RANGE)) {
            if (Bukkit.isOwnedByCurrentRegion(player)) (usesPack.test(player) ? with : without).add(player);
        }
        Parts parts = shown.get(id);
        if (parts != null && !(parts.all().stream().allMatch(TitanStandLook::here) && at.equals(parts.at))) {
            forget(id); // pushed, teleported, or another plugin removed something
            parts = null;
        }
        if (with.isEmpty() && without.isEmpty()) {
            if (parts != null && ++parts.idle >= IDLE_CHECKS) forget(id);
            return;
        }
        if (parts == null) {
            clearLeftovers(stand);
            parts = new Parts();
            parts.at = at;
            shown.put(id, parts);
        }
        parts.idle = 0;
        parts.age++;

        if (parts.cooled != cooled) {
            parts.cooled = cooled;
            parts.blocks.forEach(this::remove);
            parts.blocks.clear();
        }
        if (!without.isEmpty() && parts.blocks.isEmpty()) {
            for (Piece piece : BLOCKS) parts.blocks.add(block(stand, at, piece));
            if (cooled) parts.blocks.add(block(stand, at, COOLANT));
        }
        if (!with.isEmpty() || !parts.model.isEmpty()) updateModel(stand, at, parts, lights);

        for (Player player : with) show(player, parts.model.values(), parts.blocks);
        for (Player player : without) show(player, parts.blocks, parts.model.values());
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
        if (parts.cooled) part(stand, at, parts, "cell", "cell");
        else drop(parts, "cell");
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
        Rig model = rig;
        Vector3f pivot = model == null ? new Vector3f() : new Vector3f(model.bones().get(model.index(bone)).pivot());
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

    private static <T extends Display> @NotNull T spawn(@NotNull ArmorStand stand, @NotNull Location at, @NotNull Class<T> type,
                                                        @NotNull Consumer<T> setup) {
        return at.getWorld().spawn(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, display -> {
            display.setPersistent(false);
            display.getPersistentDataContainer().set(PART, PersistentDataType.STRING, stand.getUniqueId().toString());
            setup.accept(display);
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
            if (near instanceof Display && id.equals(near.getPersistentDataContainer().get(PART, PersistentDataType.STRING))) remove(near);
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
