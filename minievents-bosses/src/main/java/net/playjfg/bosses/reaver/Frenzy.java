package net.playjfg.bosses.reaver;

import net.playjfg.bosses.config.BossesConfig;
import org.jetbrains.annotations.NotNull;

/**
 * Counts the Blood Reaver's Frenzy stacks and works out what they give him. Only numbers, no game code.
 * Changed on the boss's thread; the stack count can be read from any thread.
 */
public final class Frenzy {

    private final BossesConfig.FrenzySettings settings;
    private volatile int stacks;
    private long lastLanded = Long.MIN_VALUE;
    private boolean locked;
    private boolean losesHalf;

    public Frenzy(@NotNull BossesConfig.FrenzySettings settings) {
        this.settings = settings;
    }

    /**
     * An attack hit someone. One that hits several players in the same tick only counts once.
     *
     * @return true if that added a stack
     */
    public boolean landed(long tick) {
        if (!settings.enabled || tick == lastLanded) return false;
        lastLanded = tick;
        if (stacks >= max()) return false;
        stacks++;
        return true;
    }

    /** @return true if he went too long without landing a hit and just lost stacks */
    public boolean expire(long tick) {
        if (locked || stacks == 0 || tick - lastLanded < settings.resetSeconds * 20) return false;
        stacks = losesHalf ? stacks / 2 : 0;
        lastLanded = tick; // with half left, the next loss is a full wait away
        return true;
    }

    /** While locked he stays at max stacks, even without landing hits. */
    public void lock() {
        if (!settings.enabled) return;
        locked = true;
        stacks = max();
    }

    /** Back to normal, keeping the stacks he has. */
    public void unlock(long tick) {
        locked = false;
        lastLanded = tick;
    }

    public void clear() {
        locked = false;
        stacks = 0;
    }

    /** From now on, missing only costs half the stacks instead of all. */
    public void loseOnlyHalf() {
        losesHalf = true;
    }

    public int stacks() { return stacks; }
    public int max() { return Math.max(1, settings.maxStacks); }
    public boolean isFull() { return stacks >= max(); }

    /** 0 with no stacks, 1 at max. */
    public double level() {
        return (double) stacks / max();
    }

    /** Ticks between his normal hits right now. */
    public int attackInterval() {
        int calm = Math.max(1, settings.attackIntervalTicks), full = Math.max(1, settings.attackIntervalTicksFull);
        return (int) Math.round(calm + (full - calm) * level());
    }

    /** Extra damage as a fraction: 0.3 = 30% more. */
    public double damageBonus() {
        return Math.max(0, settings.damagePercentFull) / 100 * level();
    }

    /** An attack's damage with the current bonus. */
    public double scale(double damage) {
        return damage * (1 + damageBonus());
    }

    /** Extra movement speed as a fraction. */
    public double speedBonus() {
        return Math.max(0, settings.speedPercentFull) / 100 * level();
    }
}
