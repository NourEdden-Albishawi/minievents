package net.playjfg.bosses.core;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One boss attack. Only one runs at a time. Everything here is called on the boss's own thread.
 * A new instance is made for each fight, so fields are safe to use as per-cast state.
 */
public interface BossAbility {

    @NotNull String id();

    /** The death-messages key for its hits. Only different from the id if it uses other attacks inside it. */
    default @NotNull String hitCause() {
        return id();
    }

    /** The name of the sound when it starts, see sounds.txt. */
    default @NotNull String sound() {
        return id();
    }

    boolean enabled();

    int cooldownSeconds();

    /** Sent to nearby players when it starts. Null or empty for none. */
    @Nullable String message();

    /** False to skip it this time, for example when no one is in range. */
    default boolean canUse(@NotNull BossFight fight) {
        return true;
    }

    void start(@NotNull BossFight fight);

    /**
     * Called every tick after start.
     *
     * @param ticks ticks since start, starting at 1
     * @return true when the ability is done
     */
    boolean tick(@NotNull BossFight fight, int ticks);

    /** The fight ended mid-ability: undo anything that would otherwise stay (frozen AI, glowing...). */
    default void cancel(@NotNull BossFight fight) {}
}
