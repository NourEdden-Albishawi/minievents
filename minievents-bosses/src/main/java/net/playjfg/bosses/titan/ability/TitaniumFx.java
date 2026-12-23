package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import org.bukkit.Location;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

/** Effects only the Titan uses. */
public final class TitaniumFx {

    private TitaniumFx() {}

    /** Titanium chunks and bars bursting out of the boss when it breaks apart. Uses debris-percent too. */
    public static void shatter(@NotNull BossFight fight, @NotNull Location center, double size) {
        if (!fight.settings().visuals().deathShatter) return;
        Location middle = center.clone().add(0, size * 0.5, 0);
        DisplayFx.debris(fight, middle, Material.IRON_BLOCK.createBlockData(), 18, 3.5);
        DisplayFx.debris(fight, middle, Material.IRON_BARS.createBlockData(), 8, 4.5);
        DisplayFx.debris(fight, middle, Material.IRON_CHAIN.createBlockData(), 6, 3.0);
    }
}
