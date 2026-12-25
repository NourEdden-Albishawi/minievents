package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/** Effects only the Beastmaster and his beasts use. */
public final class BeastFx {

    public static final Look DIRT = Look.of(Material.COARSE_DIRT);
    public static final Look ROOTS = Look.of(Material.ROOTED_DIRT);
    public static final Look MUD = Look.of(Material.PACKED_MUD);
    public static final Look BONE = Look.of(Material.BONE_BLOCK);
    public static final Look DUST = Look.of(Material.BROWN_CONCRETE_POWDER);
    public static final Look PALE_DUST = Look.of(Material.LIGHT_GRAY_CONCRETE_POWDER);
    public static final Look WOOD = Look.of(Material.DARK_OAK_PLANKS);
    public static final Look GOLD = Look.of(Material.GOLD_BLOCK);
    public static final Look EMERALD = Look.of(Material.EMERALD_BLOCK);
    /** The light in the eyes of the beasts. */
    public static final Look AMBER = Look.bright(Material.ORANGE_CONCRETE);
    public static final Look RAGE = Look.bright(Material.MAGMA_BLOCK);
    public static final Look GREEN = Look.bright(Material.LIME_CONCRETE);
    public static final Look GLINT = Look.bright(Material.WHITE_STAINED_GLASS);
    static final Look SPIRIT = Look.bright(Material.LIGHT_BLUE_STAINED_GLASS);
    /** Shows where something is going to hit. */
    static final Look DANGER = Look.bright(Material.RED_CONCRETE);

    private BeastFx() {}

    /** Hooves tear up the ground: clods fly, and dust hangs in the air. */
    public static void hooves(@NotNull BossFight fight, @NotNull Location at, int count, double wide) {
        fight.fx().burst(at.clone().add(0, 0.2, 0), count, wide, Look.ground(at), DIRT);
        fight.fx().puff(at.clone().add(0, 0.2, 0), Math.max(1, count / 2), wide * 0.7, 0.55f, DUST, PALE_DUST);
    }

    /** A roar one can see: rings of air, and everything loose is blown away. */
    public static void blast(@NotNull BossFight fight, @NotNull Location at, double radius, @NotNull Look look) {
        fight.fx().ring(at, 1, radius, 7, 0.6f, look);
        fight.fx().ring(at.clone().add(0, 0.9, 0), 0.8, radius * 0.85, 9, 0.35f, GLINT);
        fight.fx().ring(at.clone().add(0, 1.8, 0), 0.6, radius * 0.6, 11, 0.25f, look);
        fight.ground().wave(at, 1.5, radius, 1.1, 0.8, 70);
        hooves(fight, at, 14, radius * 0.6);
    }

    /** A long, thin thrust through the air. */
    static void thrust(@NotNull BossFight fight, @NotNull Location from, @NotNull Vector facing, double reach) {
        Vector3f way = facing.toVector3f().normalize(), none = new Vector3f(way).mul(0.6f), end = new Vector3f(way).mul((float) reach);
        Vector3f middle = new Vector3f(way).mul((float) reach * 0.45f);
        fight.fx().piece(from, GLINT, Pose.bar(none, new Vector3f(way).mul(0.8f), 0.3f, 0.3f))
                .to(2, Pose.bar(none, end, 0.16f, 0.16f))
                .to(4, Pose.bar(middle, end, 0.01f, 0.01f))
                .gone();
        fight.fx().sparks(from.clone().add(facing.clone().normalize().multiply(reach)), 6, 1.3, GLINT, AMBER);
    }
}
