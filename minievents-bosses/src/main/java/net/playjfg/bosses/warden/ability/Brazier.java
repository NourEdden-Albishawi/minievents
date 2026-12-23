package net.playjfg.bosses.warden.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.concurrent.atomic.AtomicInteger;

/** One fire that keeps players warm during Absolute Zero. Made of display entities, so the arena isn't changed. */
final class Brazier {

    private static final Particle.DustOptions WARM = new Particle.DustOptions(Color.fromRGB(0xFFA033), 1.3f);

    private final BossFight fight;
    private final BossesConfig.AbsoluteZero settings;
    private final Location at;
    private final Interaction hitbox;
    private final @Nullable BlockDisplay base;
    private final @Nullable BlockDisplay fire;
    private final @Nullable TextDisplay tag;
    /** Ticks of fire left. 0 = out for good. */
    private final AtomicInteger burnLeft;

    private Brazier(@NotNull BossFight fight, @NotNull BossesConfig.AbsoluteZero settings, @NotNull Location at, @NotNull Interaction hitbox) {
        this.fight = fight;
        this.settings = settings;
        this.at = at;
        this.hitbox = hitbox;
        this.burnLeft = new AtomicInteger(Math.max(1, settings.burnSeconds) * 20);
        this.base = fight.spawnTracked(at, BlockDisplay.class, d -> {
            d.setBlock(Material.POLISHED_BLACKSTONE.createBlockData());
            d.setTransformationMatrix(new Matrix4f().scale(1.1f, 0.6f, 1.1f).translate(-0.5f, 0, -0.5f));
        });
        this.fire = fight.spawnTracked(at, BlockDisplay.class, d -> {
            d.setBlock(campfire(true));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformationMatrix(new Matrix4f().translate(-0.6f, 0.6f, -0.6f).scale(1.2f));
        });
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
        at.getWorld().playSound(at, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.8f);
        at.getWorld().spawnParticle(Particle.FLAME, at.clone().add(0, 1, 0), 25, 0.3, 0.3, 0.3, 0.05);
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
        if (ticks % 5 == 0) {
            // The ring flickers when the fire is about to die.
            if (burnLeft.get() > 80 || ticks % 10 == 0) IceFx.circle(at, settings.brazierRadius, WARM);
            at.getWorld().spawnParticle(Particle.FLAME, at.clone().add(0, 1, 0), 2, 0.2, 0.1, 0.2, 0.01);
        }
        if (ticks % 10 == 0) updateTag();
        if (ticks % 30 == 0) at.getWorld().playSound(at, Sound.BLOCK_CAMPFIRE_CRACKLE, 1.5f, 1f);
        return false;
    }

    private void goOut() {
        if (fire != null && fire.isValid()) {
            fire.setBlock(campfire(false));
            fire.setBrightness(null);
        }
        at.getWorld().playSound(at, Sound.BLOCK_FIRE_EXTINGUISH, 2f, 0.7f);
        at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 25, 0.3, 0.4, 0.3, 0.03);
        updateTag();
    }

    private void updateTag() {
        if (tag == null || !tag.isValid()) return;
        tag.text(isLit()
                ? MessageService.parse(settings.brazierTag, Placeholder.unparsed("time", String.valueOf((burnLeft.get() + 19) / 20)))
                : MessageService.parse(settings.brazierOutTag));
    }

    void remove() {
        burnLeft.set(0);
        fight.removeLater(hitbox, 0);
        for (Display part : new Display[]{base, fire, tag}) {
            if (part != null) fight.removeLater(part, 0);
        }
    }

    private static @NotNull BlockData campfire(boolean lit) {
        BlockData data = Material.CAMPFIRE.createBlockData();
        if (data instanceof Lightable lightable) lightable.setLit(lit);
        return data;
    }
}
