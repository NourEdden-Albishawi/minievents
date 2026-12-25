package net.playjfg.bosses.reaver;

import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.reaver.ability.BloodFx;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/** Blood covers the ground around the Blood Reaver. The more Frenzy he has, the more of it. */
final class ReaverArena extends Arena {

    private final Frenzy frenzy;

    ReaverArena(@NotNull BossFight fight, @NotNull Frenzy frenzy) {
        super(fight);
        this.frenzy = frenzy;
    }

    @Override
    protected void step(@NotNull Mob mob, @NotNull Location foot) {
        ground.cover(foot, 1, 36, 2 + (int) Math.round(3 * frenzy.level()), BloodFx.BLOOD, BloodFx.DARK);
        fx.burst(foot.clone().add(0, 0.1, 0), 2, 0.9, 0.5, BloodFx.BLOOD, BloodFx.DARK);
        if (frenzy.level() > 0.6) BloodFx.veins(fight, foot, 3, 1.6, 14);
    }

    @Override
    protected void stir(@NotNull Mob mob) {
        Location at = mob.getLocation();
        double wild = 0.6 + 0.4 * frenzy.level();
        fight.sound("stir", at);
        switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> { // his heart beats through the ground
                BloodFx.veins(fight, at, 7, radius * 0.7 * wild, 46);
                fx.ring(at, 1, radius * 0.6, 14, 0.3f, BloodFx.GLOW);
                ground.shake(at, radius * 0.4, 0.2, 14);
            }
            case 1 -> { // pools open up, with spikes in them
                for (int i = 0; i < 3; i++) {
                    Location spot = Ground.at(somewhere(mob, 4), 2, 4);
                    if (spot == null) continue;
                    ground.cover(spot, 2.2, 50, 10, BloodFx.BLOOD, BloodFx.BLOOD, BloodFx.DARK);
                    BloodFx.spikes(fight, spot, 0, 1.4, 3, 1.8 * wild);
                }
            }
            default -> ground.rain(at, radius * 0.8, (int) (26 * wild), 30, 0.07f, 0.7f, 8, BloodFx.BLOOD, BloodFx.THICK);
        }
    }
}
