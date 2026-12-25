package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

/** Effects only the Blood Reaver uses. */
public final class BloodFx {

    public static final Look BLOOD = Look.of(Material.RED_CONCRETE);
    public static final Look DARK = Look.of(Material.NETHER_WART_BLOCK);
    public static final Look THICK = Look.of(Material.REDSTONE_BLOCK);
    public static final Look GLOW = Look.bright(Material.RED_CONCRETE);
    public static final Look GLASS = Look.bright(Material.RED_STAINED_GLASS);
    /** The edge of a vein in the ground. */
    public static final Look VEIN = Look.of(Material.CRIMSON_HYPHAE);
    /** Shows where something is going to hit. */
    static final Look MARK = GLOW;

    private BloodFx() {}

    /** Blood splashes out of a point and leaves puddles. */
    public static void splash(@NotNull BossFight fight, @NotNull Location at, int count, double spread) {
        fight.fx().burst(at, count, spread, BLOOD, DARK, THICK);
        fight.ground().cover(at, spread * 0.55, 46, count / 2 + 2, BLOOD, DARK);
    }

    /** Glowing veins run through the ground. */
    public static void veins(@NotNull BossFight fight, @NotNull Location at, int count, double length, int stay) {
        fight.ground().cracks(at, count, length, stay, VEIN, GLOW);
    }

    /** Spikes of hard blood shoot out of the ground around a point. */
    public static void spikes(@NotNull BossFight fight, @NotNull Location at, double from, double to, int count, double height) {
        fight.ground().spikes(at, from, to, count, height, 16, DARK, THICK, BLOOD);
    }
}
