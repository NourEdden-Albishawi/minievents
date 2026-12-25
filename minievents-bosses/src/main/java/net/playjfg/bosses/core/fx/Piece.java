package net.playjfg.bosses.core.fx;

import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One block or item of an effect. It moves from pose to pose and is gone at the end. The server only says where it goes
 * next, the players' games do the moving, so it costs next to nothing.
 *
 * Every step comes after the one before: {@code piece.to(4, high).to(6, low).rest(10).gone()}
 */
public final class Piece {

    /** Isn't there, because effects are off or there are enough already. All steps do nothing. */
    static final Piece NONE = new Piece(null, null);

    private final Stage stage;
    private final @Nullable Display display;
    /** When the next step starts. The players' games have to show it once before it can move. */
    private int clock = 1;

    Piece(@Nullable Stage stage, @Nullable Display display) {
        this.stage = stage;
        this.display = display;
    }

    /** Null if it isn't there. */
    public @Nullable Display display() {
        return display;
    }

    /** Moves to this pose in so many ticks. */
    public @NotNull Piece to(int ticks, @NotNull Transformation pose) {
        if (display == null) return this;
        display.getScheduler().runDelayed(stage.plugin(), t -> animate(display, ticks, pose), null, clock);
        clock += Math.max(1, ticks);
        return this;
    }

    /** Stays as it is for a while. */
    public @NotNull Piece rest(int ticks) {
        clock += Math.max(0, ticks);
        return this;
    }

    /** Does something else now, on the same thread. */
    public @NotNull Piece then(@NotNull Runnable task) {
        if (display != null) display.getScheduler().runDelayed(stage.plugin(), t -> task.run(), null, clock);
        return this;
    }

    public void gone() {
        if (display != null) stage.removeLater(display, clock);
    }

    /** Gone right now, whatever it was going to do. */
    public void remove() {
        if (display != null) stage.removeLater(display, 0);
    }

    /** Lets a display that's there already move to another pose. */
    public static void animate(@NotNull Display display, int ticks, @NotNull Transformation pose) {
        if (!display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(pose);
    }
}
