package net.playjfg.bosses.warden.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/** One fire that keeps players warm during Absolute Zero. Made of display entities, so the arena isn't changed. */
final class Brazier {

    private static final Look WARM = Look.bright(Material.ORANGE_CONCRETE), EMBER = Look.bright(Material.SHROOMLIGHT);
    private static final Look STONE = Look.of(Material.POLISHED_BLACKSTONE), FLAMES = Look.bright(Material.FIRE);
    private static final Look SMOKE = Look.of(Material.GRAY_CONCRETE_POWDER), DARK_SMOKE = Look.of(Material.BLACK_CONCRETE_POWDER);

    private final BossFight fight;
    private final BossesConfig.AbsoluteZero settings;
    private final Location at;
    private final Interaction hitbox;
    private final Piece base, bowl, flames;
    private final @Nullable BlockDisplay fire;
    private final @Nullable TextDisplay tag;
    /** Shows how far the warmth reaches. */
    private final Orbit ring;
    /** Ticks of fire left. 0 = out for good. */
    private final AtomicInteger burnLeft;

    private Brazier(@NotNull BossFight fight, @NotNull BossesConfig.AbsoluteZero settings, @NotNull Location at, @NotNull Interaction hitbox) {
        this.fight = fight;
        this.settings = settings;
        this.at = at;
        this.hitbox = hitbox;
        this.burnLeft = new AtomicInteger(Math.max(1, settings.burnSeconds) * 20);
        Quaternionf straight = new Quaternionf();
        this.base = fight.fx().sign(at, STONE, Pose.standing(0, 0, 0, 0.7f, 0.4f, 0.7f, straight));
        this.bowl = fight.fx().sign(at, STONE, Pose.standing(0, 0.35f, 0, 1.3f, 0.25f, 1.3f, straight));
        Transformation logs = Pose.standing(0, 0.6f, 0, 1.2f, 1.2f, 1.2f, straight);
        this.fire = (BlockDisplay) fight.fx().sign(at, Look.of(campfire(true)), logs).display();
        if (fire != null) fire.setBrightness(new Display.Brightness(15, 15));
        this.flames = fight.fx().sign(at, FLAMES, flames(0.2f));
        flames.to(8, flames(1));
        this.ring = Orbit.circle(fight.fx(), at, settings.brazierRadius, WARM);
        this.tag = fight.spawnTracked(at.clone().add(0, 2.3, 0), TextDisplay.class, d -> {
            d.setBillboard(Display.Billboard.CENTER);
            d.setBrightness(new Display.Brightness(15, 15));
        });
        updateTag();
    }

    /** Null if this spot isn't on the current thread's region. */
    static @Nullable Brazier place(@NotNull BossFight fight, @NotNull BossesConfig.AbsoluteZero settings, @NotNull Location at) {
        Interaction hitbox = fight.spawnTracked(at, Interaction.class, i -> {
            i.setInteractionWidth(1.6f);
            i.setInteractionHeight(1.9f);
            i.setResponsive(true); // the arm swings on click
        });
        return hitbox == null ? null : new Brazier(fight, settings, at, hitbox);
    }

    boolean isLit() {
        return burnLeft.get() > 0;
    }

    boolean owns(@NotNull Entity entity) {
        return hitbox.getUniqueId().equals(entity.getUniqueId());
    }

    /** Whether a spot is inside the warm ring. Safe from any thread. */
    boolean warms(@NotNull Location spot) {
        if (!isLit() || !at.getWorld().equals(spot.getWorld())) return false;
        double dx = spot.getX() - at.getX(), dz = spot.getZ() - at.getZ();
        return dx * dx + dz * dz <= settings.brazierRadius * settings.brazierRadius && Math.abs(spot.getY() - at.getY()) <= 5;
    }

    /** @return false if it's already out or full, so no fuel should be used */
    boolean refuel() {
        int max = Math.max(Math.max(1, settings.burnSeconds), settings.maxBurnSeconds) * 20;
        int before = burnLeft.getAndUpdate(left -> left <= 0 || left > max - 20 ? left : Math.min(max, left + Math.max(0, settings.fuelSeconds) * 20));
        if (before <= 0 || before > max - 20) return false;
        fight.sound("brazier-fuel", at);
        fight.fx().sparks(at.clone().add(0, 1, 0), 10, 2.2, WARM, EMBER);
        fight.fx().ring(at, 0.6, settings.brazierRadius, 8, 0.4f, WARM);
        updateTag();
        return true;
    }

    /** Boss thread, every tick. @return true on the tick it goes out */
    boolean tick(int ticks) {
        if (!isLit()) return false;
        if (burnLeft.updateAndGet(left -> Math.max(0, left - 1)) == 0) {
            goOut();
            return true;
        }
        int left = burnLeft.get();
        if (ticks % 5 == 0) {
            // It gets smaller while it burns down, and flickers when it's about to die.
            boolean weak = left <= 80 && ticks % 10 == 0;
            Display burning = flames.display();
            if (burning != null) Piece.animate(burning, 5, flames(weak ? 0.25f : Math.min(1, 0.45f + left / 600f)));
            Display.Brightness light = new Display.Brightness(weak ? 2 : 15, weak ? 2 : 15);
            for (Display dash : ring.pieces()) dash.setBrightness(light);
            ring.update(at, ticks * 0.012, settings.brazierRadius, 0.1, 5);
        }
        if (ticks % 12 == 0) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            Location from = at.clone().add(random.nextDouble(-0.3, 0.3), 1, random.nextDouble(-0.3, 0.3));
            fight.fx().fly(from, from.clone().add(random.nextDouble(-0.5, 0.5), random.nextDouble(1.2, 2.2), random.nextDouble(-0.5, 0.5)), 14, 0.12f, EMBER);
        }
        if (ticks % 10 == 0) updateTag();
        if (ticks % 30 == 0) fight.sound("brazier", at);
        return false;
    }

    private void goOut() {
        if (fire != null && fire.isValid()) {
            fire.setBlock(campfire(false));
            fire.setBrightness(null);
        }
        flames.remove();
        ring.remove();
        fight.sound("brazier-out", at);
        fight.fx().puff(at.clone().add(0, 0.8, 0), 9, 1, 0.6f, SMOKE, DARK_SMOKE);
        fight.ground().cover(at, 2.5, 60, 14, IceFx.SNOW, IceFx.PACKED);
        updateTag();
    }

    /** @param size 1 = burns as high as it can */
    private static @NotNull Transformation flames(float size) {
        return Pose.standing(0, 0.75f, 0, 0.95f, 1.3f * size, 0.95f, new Quaternionf());
    }

    private void updateTag() {
        if (tag == null || !tag.isValid()) return;
        tag.text(isLit()
                ? MessageService.parse(settings.brazierTag, Placeholder.unparsed("time", String.valueOf((burnLeft.get() + 19) / 20)))
                : MessageService.parse(settings.brazierOutTag));
    }

    void remove() {
        burnLeft.set(0);
        ring.remove();
        for (Piece part : new Piece[]{base, bowl, flames}) part.remove();
        for (Entity part : new Entity[]{hitbox, fire, tag}) {
            if (part != null) fight.removeLater(part, 0);
        }
    }

    private static @NotNull BlockData campfire(boolean lit) {
        BlockData data = Material.CAMPFIRE.createBlockData();
        if (data instanceof Lightable lightable) lightable.setLit(lit);
        return data;
    }
}
