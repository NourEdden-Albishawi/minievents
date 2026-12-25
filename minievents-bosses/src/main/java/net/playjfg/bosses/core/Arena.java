package net.playjfg.bosses.core;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.fx.Effects;
import net.playjfg.bosses.core.fx.GroundFx;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/**
 * How the place itself reacts to a boss: its steps leave marks, and now and then something happens to the blocks around it.
 * Only for show, nothing in the world is changed. On the boss's thread.
 */
public abstract class Arena {

    protected final BossFight fight;
    protected final Effects fx;
    protected final GroundFx ground;
    /** How far from the boss things happen. */
    protected final double radius;
    private final BossesConfig.Arena settings;
    private int steps;
    private long next;

    protected Arena(@NotNull BossFight fight) {
        this.fight = fight;
        this.fx = fight.fx();
        this.ground = fight.ground();
        this.settings = fight.settings().arena();
        this.radius = Math.max(2, settings.radius);
    }

    /** One of its feet came down here. */
    protected abstract void step(@NotNull Mob mob, @NotNull Location foot);

    /** Time for something to happen nearby. */
    protected abstract void stir(@NotNull Mob mob);

    /** @param steps how many steps it has made in this fight */
    final void tick(@NotNull Mob mob, int steps, long ticks) {
        boolean stepped = steps != this.steps;
        this.steps = steps;
        if (mob.isInvisible() || !mob.isValid()) return; // it would give it away
        if (stepped && mob.isOnGround()) {
            Location foot = foot(mob, steps % 2 == 1);
            fight.sound("step", foot);
            if (settings.steps) step(mob, foot);
        }
        if (!settings.enabled || ticks < next) return;
        int least = Math.max(1, settings.secondsMin);
        next = ticks + 20L * ThreadLocalRandom.current().nextInt(least, Math.max(least, settings.secondsMax) + 1);
        if (ticks > 40) stir(mob);
    }

    private static @NotNull Location foot(@NotNull Mob mob, boolean left) {
        Location at = mob.getLocation();
        at.setYaw(mob.getBodyYaw());
        at.setPitch(0);
        Vector front = at.getDirection().multiply(mob.getWidth() * 0.25);
        Vector side = new Vector(-front.getZ(), 0, front.getX()).multiply(left ? -1 : 1);
        return at.add(front).add(side);
    }

    /** A place somewhere around the boss, at the same height. */
    protected final @NotNull Location somewhere(@NotNull Mob mob, double least) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2), distance = random.nextDouble(Math.min(least, radius - 0.1), radius);
        return mob.getLocation().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
    }
}
