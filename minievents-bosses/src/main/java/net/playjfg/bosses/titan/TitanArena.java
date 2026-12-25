package net.playjfg.bosses.titan;

import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.titan.ability.TitaniumFx;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/** The Titan is so heavy that the ground breaks under him, and so magnetic that it floats up. */
final class TitanArena extends Arena {

    TitanArena(@NotNull BossFight fight) {
        super(fight);
    }

    @Override
    protected void step(@NotNull Mob mob, @NotNull Location foot) {
        ground.shake(foot, 1.7, 0.25, 6);
        ground.cracks(foot, 3, 1.2, 16, TitaniumFx.CRACK, null);
        fx.burst(foot, 2, 1, 0.5, Look.ground(foot));
    }

    @Override
    protected void stir(@NotNull Mob mob) {
        Location at = mob.getLocation();
        fight.sound("stir", at);
        switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> ground.rocks(at, 2.5, radius * 0.7, 7, 2.8, 42);
            case 1 -> {
                ground.cracks(at, 6, radius * 0.6, 50, TitaniumFx.CRACK, TitaniumFx.ENERGY);
                ground.shake(at, radius * 0.5, 0.3, 24);
            }
            default -> {
                for (int i = 0; i < 3; i++) {
                    Location spot = Ground.at(somewhere(mob, 4), 2, 4);
                    if (spot == null) continue;
                    ground.cracks(spot, 4, 2, 40, TitaniumFx.CRACK, TitaniumFx.ENERGY);
                    ground.spikes(spot, 0, 1.6, 4, 1.3, 26, TitaniumFx.PLATE, TitaniumFx.IRON);
                }
            }
        }
    }
}
