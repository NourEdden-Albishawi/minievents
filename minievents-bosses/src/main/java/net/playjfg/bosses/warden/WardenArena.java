package net.playjfg.bosses.warden;

import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.warden.ability.IceFx;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/** Everything around the Frost Warden freezes. */
final class WardenArena extends Arena {

    WardenArena(@NotNull BossFight fight) {
        super(fight);
    }

    @Override
    protected void step(@NotNull Mob mob, @NotNull Location foot) {
        ground.cover(foot, 1.3, 34, 4, IceFx.SNOW, IceFx.PACKED, IceFx.SNOW);
        if (ThreadLocalRandom.current().nextInt(3) == 0) ground.spikes(foot, 0.7, 1.7, 1, 0.7, 22, IceFx.PACKED, IceFx.BLUE);
    }

    @Override
    protected void stir(@NotNull Mob mob) {
        Location at = mob.getLocation();
        fight.sound("stir", at);
        switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> { // crystals grow and break
                for (int i = 0; i < 3; i++) {
                    Location spot = Ground.at(somewhere(mob, 4), 2, 4);
                    if (spot == null) continue;
                    ground.cover(spot, 1.8, 40, 7, IceFx.SNOW, IceFx.PACKED);
                    ground.spikes(spot, 0, 1.3, 3, 2.2, 32, IceFx.PACKED, IceFx.BLUE);
                }
            }
            case 1 -> { // the frost spreads
                fx.ring(at, 1, radius * 0.6, 16, 0.3f, IceFx.LIGHT);
                ground.cover(at, radius * 0.55, 60, 45, IceFx.SNOW, IceFx.SNOW, IceFx.PACKED);
            }
            default -> { // a gust of wind with hail in it
                IceFx.gust(fight, at, 16, radius * 0.7);
                ground.rain(at, radius * 0.7, 14, 20, 0.12f, 0.35f, 7, IceFx.PACKED, IceFx.SNOW);
            }
        }
    }
}
