package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Location;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;

/** Effects only the Titan uses. */
public final class TitaniumFx {

    public static final Look IRON = Look.of(Material.IRON_BLOCK);
    public static final Look PLATE = Look.of(Material.LIGHT_GRAY_CONCRETE);
    public static final Look BARS = Look.of(Material.IRON_BARS);
    public static final Look CHAIN = Look.of(Material.IRON_CHAIN);
    /** The light inside of him. */
    public static final Look ENERGY = Look.bright(Material.LIGHT_BLUE_CONCRETE);
    public static final Look LIGHT = Look.bright(Material.SEA_LANTERN);
    public static final Look GLASS = Look.bright(Material.LIGHT_BLUE_STAINED_GLASS);
    /** The dark edge of a crack in the ground. */
    public static final Look CRACK = Look.of(Material.POLISHED_BLACKSTONE);
    public static final Look WARNING = Look.bright(Material.RED_CONCRETE);

    private TitaniumFx() {}

    /** He breaks apart: titanium and light burst out of him, and the ground gives way. */
    public static void shatter(@NotNull BossFight fight, @NotNull Location at, double size) {
        Location middle = at.clone().add(0, size * 0.5, 0);
        fight.fx().flash(middle, (float) size, LIGHT, ENERGY);
        fight.fx().beam(at, 45, 2.2f, 26, GLASS, LIGHT);
        fight.fx().ring(at, 1, 14, 12, 0.5f, ENERGY);
        fight.ground().cracks(at, 7, 8, 60, CRACK, ENERGY);
        fight.ground().wave(at, 2, 11, 0.8, 1.1, 70);
        if (!fight.settings().visuals().deathShatter) return;
        fight.fx().burst(middle, 26, 5, 4, IRON, PLATE, BARS, CHAIN);
    }

    /** Shards that shoot straight out in a ring. */
    static void shards(@NotNull BossFight fight, @NotNull Location center, @NotNull Look look, int count, double radius) {
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 / count * i;
            float x = (float) Math.cos(angle), z = (float) Math.sin(angle), far = (float) radius;
            // Flat, with the tip to the outside.
            Quaternionf turn = new Quaternionf().rotationY((float) (-angle - Math.PI / 2)).rotateX((float) (Math.PI / 2));
            fight.fx().piece(center, look, Pose.item(x * 0.6f, 0, z * 0.6f, 0.7f, turn))
                    .to(5, Pose.item(x * far, 0.2f, z * far, 0.8f, turn))
                    .to(3, Pose.item(x * (far + 1), 0, z * (far + 1), 0.01f, turn))
                    .gone();
        }
    }
}
