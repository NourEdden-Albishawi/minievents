package net.playjfg.bosses.warden;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds a player in place: no walking, jumping or knockback. Each reason has its own instance, so two can overlap.
 * It's never saved with the player, so a crash or logout can't leave them stuck.
 * Call on the player's thread.
 */
public final class Root {

    private static final List<Attribute> STOPPED = List.of(Attribute.MOVEMENT_SPEED, Attribute.JUMP_STRENGTH);

    private final AttributeModifier stop;
    private final AttributeModifier brace;

    public Root(@NotNull String reason) {
        NamespacedKey key = new NamespacedKey("bosses", reason);
        stop = new AttributeModifier(key,
                -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY);
        brace = new AttributeModifier(key, 1, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY);
    }

    public void hold(@NotNull Player player) {
        for (Attribute attribute : STOPPED) add(player, attribute, stop);
        add(player, Attribute.KNOCKBACK_RESISTANCE, brace);
        player.setGliding(false);
        player.setVelocity(new Vector(0, Math.min(0, player.getVelocity().getY()), 0));
    }

    public void release(@NotNull Player player) {
        for (Attribute attribute : STOPPED) remove(player, attribute);
        remove(player, Attribute.KNOCKBACK_RESISTANCE);
    }

    private static void add(@NotNull Player player, @NotNull Attribute attribute, @NotNull AttributeModifier modifier) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null && instance.getModifier(modifier.getKey()) == null) instance.addTransientModifier(modifier);
    }

    private void remove(@NotNull Player player, @NotNull Attribute attribute) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) instance.removeModifier(stop.getKey());
    }
}
