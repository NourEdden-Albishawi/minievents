package net.playjfg.bosses.titan.ability;

import net.playjfg.bosses.titan.TitanEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One Titan attack. Only one runs at a time. Everything here is called on the boss's own thread.
 * A new instance is made for each fight, so fields are safe to use as per-cast state.
 */
public interface TitanAbility {

    @NotNull String id();

    boolean enabled();

    int cooldownSeconds();

    /** Sent to nearby players when it starts. Null or empty for none. */
    @Nullable String message();

    /** False to skip it this time, for example when no one is in range. */
    default boolean canUse(@NotNull TitanEvent fight) {
        return true;
    }

    void start(@NotNull TitanEvent fight);

    /**
     * Called every tick after start.
     *
     * @param ticks ticks since start, starting at 1
     * @return true when the ability is done
     */
    boolean tick(@NotNull TitanEvent fight, int ticks);

    /** The fight ended mid-ability: undo anything that would otherwise stay (frozen AI, glowing...). */
    default void cancel(@NotNull TitanEvent fight) {}
}
