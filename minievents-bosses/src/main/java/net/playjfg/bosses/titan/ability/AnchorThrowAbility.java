package net.playjfg.bosses.titan.ability;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Chain;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.item.BossItems;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.entity.Display;
import org.bukkit.entity.Mob;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * The boss throws a giant Titan Anchor (an item display, so the resource pack model shows) in an arc
 * at where its target stood. It hits everyone near the landing spot, stays a moment on its chain,
 * then is pulled back. The target can dodge by moving.
 */
public final class AnchorThrowAbility implements BossAbility {

    private final BossesConfig.AnchorThrow settings;

    private @Nullable ItemDisplay anchor;
    private @Nullable Chain chain;
    private Location from;
    private Location landing;

    public AnchorThrowAbility(@NotNull BossesConfig.AnchorThrow settings) {
        this.settings = settings;
    }

    @Override public @NotNull String id() { return "anchor-throw"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }

    /** Sent from start() instead, because it names the target. */
    @Override public @Nullable String message() { return null; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        anchor = null;
        Mob boss = fight.boss();
        Player target = pickTarget(fight);
        if (boss == null || target == null) return;

        from = hand(boss);
        landing = target.getLocation();
        float scale = (float) Math.max(0.5, settings.scale);

        anchor = fight.spawnTracked(from, ItemDisplay.class, display -> {
            display.setItemStack(anchorLook());
            display.setBillboard(Display.Billboard.FIXED);
            display.setTeleportDuration(1);
            display.setTransformation(transform(scale, 0));
        });
        chain = new Chain(fight.fx(), from, 12, 1.3f, TitaniumFx.CHAIN);
        fight.animate("throw", 0);
        fight.announce(settings.message, Placeholder.unparsed("player", target.getName()));
        int flight = Math.max(2, settings.flightTicks);
        fight.marks().circle(landing, Math.max(0.5, settings.impactRadius), flight, TitaniumFx.WARNING);
        fight.marks().closing(landing, Math.max(0.5, settings.impactRadius), flight, TitaniumFx.WARNING);
    }

    private @NotNull ItemStack anchorLook() {
        Material material = Material.matchMaterial(settings.material);
        ItemStack stack = new ItemStack(material != null && material.isItem() && !material.isAir() ? material : Material.ANVIL);
        // Players with the resource pack see the anchor from the Titan's back instead of an anvil.
        stack.editPersistentDataContainer(tags -> tags.set(BossItems.ITEM_ID, PersistentDataType.STRING, "titan_anchor"));
        if (settings.itemModel != null && !settings.itemModel.isBlank()) {
            NamespacedKey model = NamespacedKey.fromString(settings.itemModel.trim());
            if (model != null) stack.editMeta(meta -> meta.setItemModel(model));
        }
        return stack;
    }

    private @Nullable Player pickTarget(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return null;
        List<Player> inRange = fight.fighters(settings.range);
        if (inRange.isEmpty()) return null;

        Player top = fight.topDamager();
        if (top != null && inRange.contains(top)) return top;

        Player farthest = null;
        double best = -1;
        for (Player player : inRange) {
            double distance = player.getLocation().distanceSquared(boss.getLocation());
            if (distance > best) {
                best = distance;
                farthest = player;
            }
        }
        return farthest;
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        ItemDisplay display = anchor;
        Mob boss = fight.boss();
        if (display == null || boss == null || !display.isValid()) {
            fight.stopAnimation("throw");
            return true;
        }

        int flight = Math.max(2, settings.flightTicks);
        int stayEnd = flight + Math.max(0, settings.staySeconds) * 20;
        int retractEnd = stayEnd + Math.max(1, settings.retractTicks);
        Location hand = hand(boss);
        float scale = (float) Math.max(0.5, settings.scale);

        if (ticks < flight) {
            double t = (double) ticks / flight;
            Vector pos = from.toVector().multiply(1 - t).add(landing.toVector().multiply(t));
            pos.setY(pos.getY() + settings.arcHeight * 4 * t * (1 - t));
            move(display, pos.toLocation(from.getWorld()));
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(1);
            display.setTransformation(transform(scale, ticks * 0.5f));
        } else if (ticks == flight) {
            move(display, landing);
            display.setTransformation(transform(scale, (float) Math.PI));
            impact(fight);
        } else if (ticks > stayEnd) {
            if (ticks == stayEnd + 1) {
                fight.sound("anchor-throw-back", landing);
                fight.fx().burst(landing, 6, 1.8, Look.ground(landing));
            }
            double t = Math.min(1, (double) (ticks - stayEnd) / (retractEnd - stayEnd));
            Vector pos = landing.toVector().multiply(1 - t).add(hand.toVector().multiply(t));
            move(display, pos.toLocation(landing.getWorld()));
        }
        Chain links = chain;
        if (links != null && ticks % 2 == 0) links.update(hand, display.getLocation(), 2);
        if (ticks >= retractEnd) {
            cancel(fight);
            return true;
        }
        return false;
    }

    private void impact(@NotNull BossFight fight) {
        double radius = Math.max(0.5, settings.impactRadius);
        fight.sound("anchor-throw-hit", landing);
        fight.fx().flash(landing.clone().add(0, 0.5, 0), 1.8f, TitaniumFx.LIGHT, TitaniumFx.PLATE);
        fight.fx().burst(landing.clone().add(0, 0.3, 0), 14, 3.2, 2.6, Look.ground(landing));
        fight.ground().cracks(landing, 6, radius + 1, 45, TitaniumFx.CRACK, null);
        fight.ground().wave(landing, 1, radius + 1.5, 0.8, 0.8, 30);
        int duration = Math.max(0, settings.slownessSeconds) * 20;
        int amplifier = Math.max(0, settings.slownessLevel - 1);
        for (Player player : fight.fighters(settings.range + radius)) {
            if (!player.getWorld().equals(landing.getWorld()) || player.getLocation().distanceSquared(landing) > radius * radius) continue;
            fight.hurt(player, settings.damage);
            if (duration > 0) player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, duration, amplifier));
        }
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.stopAnimation("throw");
        ItemDisplay display = anchor;
        Chain links = chain;
        anchor = null;
        chain = null;
        if (display != null) fight.removeLater(display, 0);
        if (links != null) links.remove();
    }

    private static void move(@NotNull ItemDisplay display, @NotNull Location to) {
        display.teleportAsync(to); // Folia doesn't allow plain teleport
    }

    private static @NotNull Location hand(@NotNull Mob boss) {
        return boss.getLocation().add(0, boss.getHeight() * 0.75, 0);
    }

    private static @NotNull Transformation transform(float scale, float spin) {
        return new Transformation(
                new Vector3f(),
                new AxisAngle4f(spin, 1, 0, 0),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f());
    }
}
