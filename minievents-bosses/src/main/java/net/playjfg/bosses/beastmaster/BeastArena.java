package net.playjfg.bosses.beastmaster;

import net.playjfg.bosses.beastmaster.ability.BeastFx;
import net.playjfg.bosses.core.Arena;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Ravager;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** The ground trembles under the War Beast, and other beasts dig around under it. */
final class BeastArena extends Arena {

    BeastArena(@NotNull BossFight fight) {
        super(fight);
    }

    @Override
    protected void step(@NotNull Mob mob, @NotNull Location foot) {
        if (!(mob instanceof Ravager)) { // he's on foot
            ground.plate(foot, 0.4f, 24, BeastFx.MUD);
            return;
        }
        ground.plate(foot, 0.8f, 40, BeastFx.MUD);
        ground.shake(foot, 1.6, 0.25, 4);
        fx.burst(foot.clone().add(0, 0.1, 0), 2, 1, 0.7, Look.ground(foot), BeastFx.DIRT);
    }

    @Override
    protected void stir(@NotNull Mob mob) {
        Location at = mob.getLocation();
        fight.sound("stir", at);
        switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> { // everything trembles
                ground.shake(at, radius * 0.7, 0.35, 34);
                fx.ring(at, 1, radius * 0.6, 12, 0.3f, BeastFx.AMBER);
                for (int i = 0; i < 3; i++) fx.puff(somewhere(mob, 2), 2, 0.8, 0.5f, BeastFx.DUST, BeastFx.PALE_DUST);
            }
            case 1 -> { // something digs its way through the arena
                for (int i = 0; i < 2; i++) burrow(mob);
            }
            default -> { // old bones come up
                for (int i = 0; i < 3; i++) {
                    Location spot = Ground.at(somewhere(mob, 4), 2, 4);
                    if (spot == null) continue;
                    ground.cover(spot, 1.8, 50, 7, BeastFx.DIRT, BeastFx.ROOTS, BeastFx.MUD);
                    ground.spikes(spot, 0, 1.5, 4, 1.7, 36, BeastFx.BONE);
                }
            }
        }
    }

    private void burrow(@NotNull Mob mob) {
        Location from = somewhere(mob, radius * 0.7), to = somewhere(mob, radius * 0.7);
        Vector way = to.toVector().subtract(from.toVector()).setY(0);
        double length = way.length();
        if (length < 4) return;
        way.normalize();
        List<Location> points = new ArrayList<>();
        for (double d = 0; d < length; d++) points.add(from.clone().add(way.clone().multiply(d)));
        ground.run(points, 1.6, 0.6);
    }
}
