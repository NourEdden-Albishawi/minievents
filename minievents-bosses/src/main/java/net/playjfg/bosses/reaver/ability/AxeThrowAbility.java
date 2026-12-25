package net.playjfg.bosses.reaver.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossGear;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.reaver.Frenzy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Throws both axes, which fly out and come back to him. Each can hit a player once each way.
 * He keeps chasing meanwhile, with his fists.
 */
public final class AxeThrowAbility implements BossAbility {

    /** Gives up on an axe that can't get back to him. */
    private static final int MAX_TICKS = 100;

    private final BossesConfig.AxeThrow settings;
    private final Frenzy frenzy;
    private final String weapon;
    /** Told when the axes leave his hands and when they are back. */
    private final Consumer<Boolean> thrown;
    private final List<Axe> axes = new ArrayList<>();

    public AxeThrowAbility(@NotNull BossesConfig.AxeThrow settings, @NotNull Frenzy frenzy, @NotNull String weapon,
                           @NotNull Consumer<Boolean> thrown) {
        this.settings = settings;
        this.frenzy = frenzy;
        this.weapon = weapon;
        this.thrown = thrown;
    }

    @Override public @NotNull String id() { return "axe-throw"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        axes.clear();
        Mob boss = fight.boss();
        List<Player> players = new ArrayList<>(fight.fighters(settings.range));
        Player first = BossMoves.random(players);
        if (boss == null || first == null) return;
        players.remove(first);
        Player second = BossMoves.random(players);

        Vector one = aim(boss, first);
        if (second == null) {
            // Alone: one to each side of the player, so stepping aside means picking the right moment.
            throwAxe(fight, boss, one.clone().rotateAroundY(0.12));
            throwAxe(fight, boss, one.clone().rotateAroundY(-0.12));
        } else {
            throwAxe(fight, boss, one);
            throwAxe(fight, boss, aim(boss, second));
        }
        if (axes.isEmpty()) return;
        BossMoves.face(boss, one);
        boss.swingMainHand();
        boss.swingOffHand();
        fight.fx().slash(hand(boss), one, 3, 0, true, BloodFx.GLASS);
        thrown.accept(true);
    }

    private static @NotNull Vector aim(@NotNull Mob boss, @NotNull Player player) {
        Vector direction = player.getLocation().add(0, 1, 0).toVector().subtract(hand(boss).toVector());
        return direction.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : direction.normalize();
    }

    private void throwAxe(@NotNull BossFight fight, @NotNull Mob boss, @NotNull Vector direction) {
        ItemStack look = BossGear.weapon(weapon);
        ItemStack item = look.isEmpty() ? ItemStack.of(Material.IRON_AXE) : look;
        // Players with the resource pack see the axe from his model.
        item.editPersistentDataContainer(tags -> tags.set(BossItems.ITEM_ID, PersistentDataType.STRING, "reaver_axe"));
        Location at = hand(boss);
        ItemDisplay display = fight.spawnTracked(at, ItemDisplay.class, d -> {
            d.setItemStack(item);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTeleportDuration(1);
            d.setTransformation(spin(0));
        });
        if (display != null) axes.add(new Axe(display, at, direction));
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null || axes.isEmpty() || ticks > MAX_TICKS) {
            cancel(fight);
            return true;
        }
        double speed = Math.clamp(settings.speed, 0.2, 3);
        axes.removeIf(axe -> {
            if (axe.display.isValid() && !fly(fight, boss, axe, speed, ticks)) return false;
            fight.removeLater(axe.display, 0);
            return true;
        });
        if (ticks % 6 == 0 && !axes.isEmpty()) fight.sound("axe-throw-spin", axes.getFirst().at);
        if (!axes.isEmpty()) return false;
        thrown.accept(false);
        fight.sound("axe-throw-catch", boss.getLocation());
        fight.fx().sparks(hand(boss), 8, 1.8, BloodFx.GLOW, BloodFx.THICK);
        return true;
    }

    /** @return true once the axe is back in his hand */
    private boolean fly(@NotNull BossFight fight, @NotNull Mob boss, @NotNull Axe axe, double speed, int ticks) {
        if (!axe.returning) {
            Location next = axe.at.clone().add(axe.direction.clone().multiply(speed));
            axe.flown += speed;
            if (axe.flown >= settings.range || !Bukkit.isOwnedByCurrentRegion(next) || next.getBlock().isSolid()) {
                axe.returning = true;
                fight.fx().sparks(axe.at, 6, 1.6, BloodFx.GLOW, BloodFx.THICK);
                axe.hit.clear(); // the way back can hit the same players again
            } else {
                axe.at = next;
            }
        }
        if (axe.returning) {
            Vector home = hand(boss).toVector().subtract(axe.at.toVector());
            if (home.length() <= speed + 0.5) return true;
            axe.at.add(home.normalize().multiply(speed));
        }
        axe.display.teleportAsync(axe.at); // Folia doesn't allow plain teleport
        Piece.animate(axe.display, 1, spin(ticks * 0.9f));
        trail(fight, axe, ticks);

        double reach = Math.max(0.5, settings.hitRadius);
        for (Player player : fight.fighters(settings.range + 16)) {
            Vector gap = player.getLocation().add(0, 1, 0).toVector().subtract(axe.at.toVector());
            if (Math.abs(gap.getY()) > 1.8 || gap.setY(0).length() > reach || !axe.hit.add(player.getUniqueId())) continue;
            fight.hurt(player, frenzy.scale(settings.damage));
        }
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        for (Axe axe : axes) fight.removeLater(axe.display, 0);
        axes.clear();
        thrown.accept(false);
    }

    /** It leaves red rings in the air, and blood on the ground. */
    private void trail(@NotNull BossFight fight, @NotNull Axe axe, int ticks) {
        float wide = (float) Math.max(0.2, settings.scale) * 0.75f;
        Quaternionf turn = new Quaternionf().rotationY(ticks * 0.9f);
        fight.fx().piece(axe.at, ticks % 2 == 0 ? BloodFx.GLASS : BloodFx.GLOW, Pose.block(0, 0, 0, wide, 0.05f, wide * 0.4f, turn))
                .to(6, Pose.block(0, 0, 0, wide * 0.5f, 0.02f, 0.01f, new Quaternionf(turn).rotateY(1)))
                .gone();
        if (ticks % 4 == 0) fight.fx().fly(axe.at, axe.at.clone().subtract(0, 1.4, 0), 8, 0.2f, BloodFx.BLOOD);
    }

    private static @NotNull Location hand(@NotNull Mob boss) {
        Location at = boss.getLocation().add(0, boss.getHeight() * 0.4, 0);
        at.setYaw(0);
        at.setPitch(0);
        return at;
    }

    /** Lies flat and turns like a boomerang. */
    private @NotNull Transformation spin(float angle) {
        float scale = (float) Math.max(0.2, settings.scale);
        return new Transformation(new Vector3f(), new Quaternionf().rotateY(angle),
                new Vector3f(scale, scale, scale), new Quaternionf().rotateX((float) (Math.PI / 2)));
    }

    private static final class Axe {
        private final ItemDisplay display;
        private final Vector direction;
        private final Set<UUID> hit = new HashSet<>();
        private Location at;
        private double flown;
        private boolean returning;

        private Axe(@NotNull ItemDisplay display, @NotNull Location at, @NotNull Vector direction) {
            this.display = display;
            this.at = at;
            this.direction = direction;
        }
    }
}
