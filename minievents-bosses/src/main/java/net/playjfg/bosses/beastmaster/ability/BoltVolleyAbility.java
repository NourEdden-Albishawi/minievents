package net.playjfg.bosses.beastmaster.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.BossMoves;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Pose;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The rider fires a fan of bolts from the beast's back. The beast keeps hunting meanwhile. */
public final class BoltVolleyAbility implements BossAbility {

    private static final double STEP = 0.5;

    private final BossesConfig.BoltVolley settings;
    private final List<Bolt> bolts = new ArrayList<>();
    private @Nullable UUID victim;

    public BoltVolleyAbility(@NotNull BossesConfig.BoltVolley settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "bolt-volley"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return fight.rider() != null && fight.mount() != null && !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        bolts.clear();
        Player target = BossMoves.random(fight.fighters(settings.range));
        victim = target == null ? null : target.getUniqueId();
        fight.animate(fight.rider(), "volley", Math.max(1, settings.windupTicks));
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        int windup = Math.max(1, settings.windupTicks);
        if (ticks < windup) return false;
        if (ticks == windup) fire(fight);
        List<Player> near = fight.fighters(settings.range + 16);
        bolts.removeIf(bolt -> {
            if (bolt.display.isValid() && !fly(fight, bolt, near)) return false;
            fight.removeLater(bolt.display, 0);
            return true;
        });
        return bolts.isEmpty();
    }

    private void fire(@NotNull BossFight fight) {
        Mob rider = fight.rider();
        Player target = BossMoves.find(fight, victim, settings.range + 10);
        if (target == null) target = BossMoves.random(fight.fighters(settings.range));
        // The rider can be on another thread for a moment while both are teleported.
        if (rider == null || target == null || !Bukkit.isOwnedByCurrentRegion(rider)) return;

        Location from = rider.getEyeLocation();
        from.setYaw(0);
        from.setPitch(0);
        Vector aim = target.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
        if (aim.lengthSquared() < 0.01) return;
        aim.normalize();
        rider.swingMainHand();
        fight.sound("bolt-volley-shoot", from);
        fight.fx().flash(from.clone().add(aim.clone().multiply(1.2)), 0.9f, BeastFx.GLINT, BeastFx.AMBER);

        int count = Math.clamp(settings.bolts, 1, 30);
        double spread = Math.toRadians(Math.clamp(settings.spreadDegrees, 0, 360));
        for (int i = 0; i < count; i++) {
            double angle = count == 1 ? 0 : spread * ((double) i / (count - 1) - 0.5);
            Vector direction = aim.clone().rotateAroundY(angle);
            ItemDisplay display = fight.spawnTracked(from, ItemDisplay.class, d -> {
                d.setItemStack(ItemStack.of(Material.ARROW));
                d.setBillboard(Display.Billboard.FIXED);
                d.setTeleportDuration(1);
                d.setTransformation(pointing(direction));
            });
            if (display != null) bolts.add(new Bolt(display, from.clone(), direction));
        }
    }

    /** @return true once it hit something or flew far enough */
    private boolean fly(@NotNull BossFight fight, @NotNull Bolt bolt, @NotNull List<Player> near) {
        double speed = Math.clamp(settings.speed, 0.2, 5), hitRadius = Math.max(0, settings.hitRadius);
        // In small steps, so a fast bolt can't skip past a player or a wall.
        for (double moved = 0; moved < speed; moved += STEP) {
            bolt.at.add(bolt.direction.clone().multiply(Math.min(STEP, speed - moved)));
            bolt.flown += STEP;
            if (bolt.flown > settings.range + 8 || !Bukkit.isOwnedByCurrentRegion(bolt.at)) return true;
            for (Player player : near) {
                // Most of them are nowhere near it.
                double reach = hitRadius + player.getWidth();
                if (Math.abs(player.getX() - bolt.at.getX()) > reach || Math.abs(player.getZ() - bolt.at.getZ()) > reach) continue;
                if (!BossFight.canFight(player) || !player.getBoundingBox().expand(hitRadius).contains(bolt.at.toVector())) continue;
                fight.hurt(player, settings.damage);
                fight.sound("bolt-volley-hit", bolt.at);
                fight.fx().sparks(bolt.at, 5, 1.1, BeastFx.GLINT, BeastFx.AMBER);
                return true;
            }
            Block block = bolt.at.getBlock();
            if (block.isSolid() && block.getBoundingBox().contains(bolt.at.toVector())) {
                fight.sound("bolt-volley-hit", bolt.at);
                fight.fx().burst(bolt.at, 2, 0.8, 0.6, Look.of(block.getBlockData()), BeastFx.WOOD);
                return true;
            }
        }
        bolt.display.teleportAsync(bolt.at); // Folia doesn't allow plain teleport
        // It draws a thin line through the air.
        Vector3f way = bolt.direction.toVector3f(), tail = new Vector3f(way).mul((float) -speed);
        fight.fx().piece(bolt.at, BeastFx.GLINT, Pose.bar(tail, new Vector3f(), 0.07f, 0.07f))
                .to(6, Pose.bar(tail, new Vector3f(), 0.005f, 0.005f))
                .gone();
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        for (Bolt bolt : bolts) fight.removeLater(bolt.display, 0);
        bolts.clear();
    }

    /** The arrow item's picture points to a corner, so turn that corner forward. */
    private @NotNull Transformation pointing(@NotNull Vector direction) {
        float scale = (float) Math.max(0.2, settings.scale);
        Quaternionf turn = new Quaternionf().rotationTo(new Vector3f(-1, 1, 0).normalize(), direction.toVector3f());
        return new Transformation(new Vector3f(), turn, new Vector3f(scale, scale, scale), new Quaternionf());
    }

    private static final class Bolt {
        private final ItemDisplay display;
        private final Location at;
        private final Vector direction;
        private double flown;

        private Bolt(@NotNull ItemDisplay display, @NotNull Location at, @NotNull Vector direction) {
            this.display = display;
            this.at = at;
            this.direction = direction;
        }
    }
}
