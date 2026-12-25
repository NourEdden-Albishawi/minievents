package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/** Effects only the Frost Warden uses. Blocks are never changed. */
public final class IceFx {

    public static final Look ICE = Look.of(Material.ICE);
    public static final Look PACKED = Look.of(Material.PACKED_ICE);
    public static final Look BLUE = Look.of(Material.BLUE_ICE);
    public static final Look SNOW = Look.of(Material.SNOW_BLOCK);
    /** The cold light in his eyes. */
    public static final Look LIGHT = Look.bright(Material.LIGHT_BLUE_CONCRETE);
    public static final Look GLASS = Look.bright(Material.LIGHT_BLUE_STAINED_GLASS);
    public static final Look WHITE = Look.bright(Material.WHITE_CONCRETE);
    /** Shows where something is going to hit. */
    static final Look MARK = LIGHT;

    private IceFx() {}

    /** Snow that the wind blows past this place, all of it in the same direction. */
    public static void gust(@NotNull BossFight fight, @NotNull Location at, int count, double wide) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            double x = random.nextDouble(-wide, wide), y = random.nextDouble(0.3, 4), z = random.nextDouble(-wide, wide);
            Location from = at.clone().add(x - wide, y + 1.5, z - wide * 0.4), to = at.clone().add(x + wide, y - 0.8, z + wide * 0.4);
            fight.fx().fly(from, to, random.nextInt(9, 15), (float) random.nextDouble(0.12, 0.34), random.nextInt(4) == 0 ? ICE : SNOW);
        }
    }

    /** One crystal that shoots out of the ground and sinks back later. */
    public static void crystal(@NotNull BossFight fight, @NotNull Location ground, double height, double width, int stay) {
        fight.ground().spike(ground, (float) height, (float) width, 0.3, 0, stay, PACKED, BLUE, PACKED);
    }

    /** Ice breaks here. */
    public static void shatter(@NotNull BossFight fight, @NotNull Location middle, int count, double spread) {
        fight.fx().burst(middle, count, spread, PACKED, ICE, BLUE);
        fight.fx().sparks(middle, count / 2, spread * 0.9, WHITE, LIGHT);
    }

    /** A wall of cold runs outwards, and ice grows where it has been. */
    public static void nova(@NotNull BossFight fight, @NotNull Location at, double radius) {
        fight.fx().ring(at, 1, radius, 12, 0.6f, LIGHT);
        fight.ground().cover(at, radius * 0.6, 60, 50, SNOW, PACKED, SNOW);
        fight.ground().spikes(at, 2, radius * 0.7, 14, 2.4, 30, PACKED, BLUE);
    }
}
