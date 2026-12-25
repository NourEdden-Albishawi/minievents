package net.playjfg.bosses.warden.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.warden.Root;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Locks the top damager in ice. Teammates break it, or it melts by itself. The ice is an invisible slime
 * (the part players hit) inside a block display.
 */
public final class IcePrisonAbility implements BossAbility {

    private static final Root ROOT = new Root("ice_prison");
    private static final float SIZE = 2.3f;

    private record Prison(@NotNull Player player, @NotNull Location at, @NotNull Slime hitbox, @NotNull Piece ice) {}

    private final BossesConfig.IcePrison settings;
    /** Taken by whoever ends it first: the ability, or the fight ending on another thread. */
    private final AtomicReference<Prison> prison = new AtomicReference<>();

    public IcePrisonAbility(@NotNull BossesConfig.IcePrison settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "ice-prison"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return null; } // sent from start(), with the player's name

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return target(fight) != null;
    }

    private @Nullable Player target(@NotNull BossFight fight) {
        Player top = fight.topDamager();
        return top != null && fight.fighters(settings.range).contains(top) ? top : null;
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Player player = target(fight);
        if (player == null) return;
        Location at = player.getLocation();
        at.setYaw(0);
        at.setPitch(0);

        Slime hitbox = fight.spawnTracked(at, Slime.class, slime -> {
            slime.setSize(1);
            slime.setAI(false);
            slime.setGravity(false);
            slime.setInvisible(true);
            slime.setSilent(true);
            slime.setCollidable(false);
            BossFight.setAttribute(slime, Attribute.SCALE, SIZE / 0.52);
            BossFight.setAttribute(slime, Attribute.MAX_HEALTH, Math.max(1, settings.health));
            slime.setHealth(Math.max(1, settings.health));
            slime.getPersistentDataContainer().set(BossFight.OBJECT_TAG, PersistentDataType.BYTE, (byte) 1);
            BossFight.setHealthName(slime, settings.nameTag);
        });
        if (hitbox == null) return;
        // Always there, because the others have to find it.
        Quaternionf straight = new Quaternionf();
        Piece ice = fight.fx().sign(at, IceFx.ICE, Pose.standing(0, 0, 0, SIZE, 0.05f, SIZE, straight))
                .to(5, Pose.standing(0, 0, 0, SIZE * 0.85f, SIZE, SIZE * 0.85f, straight));

        ROOT.hold(player);
        fight.cage(player, settings.prisonerCanBreak);
        prison.set(new Prison(player, at, hitbox, ice));
        fight.animate("grasp", 0);
        fight.sound("ice-prison-close", at);
        fight.ground().cover(at, 3, 60, 18, IceFx.SNOW, IceFx.PACKED);
        fight.ground().spikes(at, 1.2, 2.6, 8, 1.7, Math.max(1, settings.durationSeconds) * 20 - 10, IceFx.PACKED, IceFx.BLUE);
        fight.fx().ring(at, 4, 1, 6, 0.35f, IceFx.LIGHT);
        fight.announce(settings.message, Placeholder.unparsed("player", player.getName()));
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Prison current = prison.get();
        if (current == null) return true;
        Player player = current.player();

        // Dead, logged out, teleported away, or in a region this thread can't touch.
        boolean gone = !player.isOnline() || !Bukkit.isOwnedByCurrentRegion(player) || !BossFight.canFight(player)
                || !player.getWorld().equals(current.at().getWorld()) || player.getLocation().distanceSquared(current.at()) > 9;
        boolean broken = !current.hitbox().isValid() || current.hitbox().isDead();
        if (gone || broken || ticks >= Math.max(1, settings.durationSeconds) * 20) {
            release(fight);
            if (broken && !gone) fight.announce(settings.broken, Placeholder.unparsed("player", player.getName()));
            shatter(fight, current.at());
            return true;
        }

        if (ticks % 20 == 0) fight.hurt(player, settings.damagePerSecond);
        if (ticks % 8 == 0) fight.fx().puff(current.at().clone().add(0, 0.6, 0), 2, 1.5, 0.25f, IceFx.SNOW);
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        release(fight);
    }

    /** Frees the prisoner. Safe from any thread and more than once, so no fight ending can leave someone stuck. */
    public void release(@NotNull BossFight fight) {
        Prison current = prison.getAndSet(null);
        if (current == null) return;
        fight.uncage();
        if (!fight.plugin().isEnabled()) return;
        current.player().getScheduler().run(fight.plugin(), t -> ROOT.release(current.player()), null);
        fight.removeLater(current.hitbox(), 0);
        current.ice().remove();
    }

    private static void shatter(@NotNull BossFight fight, @NotNull Location at) {
        Location middle = at.clone().add(0, 1, 0);
        fight.sound("ice-prison-break", at);
        fight.fx().flash(middle, 2.2f, IceFx.ICE, IceFx.WHITE);
        IceFx.shatter(fight, middle, 16, 3);
    }
}
