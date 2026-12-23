package net.playjfg.bosses.reaver;

import com.destroystokyo.paper.entity.ai.GoalType;
import net.playjfg.bosses.core.BossGear;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.PigZombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/** Turns a zombified piglin into a fighter that only follows the fight's targeting. */
public final class PiglinGear {

    private PiglinGear() {}

    /** Before it joins the world. */
    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists on 26.3+ servers
    public static void setUp(@NotNull PigZombie piglin) {
        piglin.setRemoveWhenFarAway(false);
        piglin.setCanPickupItems(false);
        piglin.setAdult();
    }

    /** After it joined the world, because piglins can spawn as babies, riding, or with their own gear. */
    public static void arm(@NotNull PigZombie piglin, @NotNull String weapon) {
        piglin.setAdult();
        Entity mount = piglin.getVehicle();
        if (mount != null) {
            piglin.leaveVehicle();
            mount.remove();
        }
        ItemStack item = BossGear.weapon(weapon);
        EntityEquipment equipment = piglin.getEquipment();
        equipment.clear();
        equipment.setItemInMainHand(item);
        equipment.setItemInOffHand(item);
        Bukkit.getMobGoals().removeAllGoals(piglin, GoalType.TARGET); // the fight picks targets instead
    }
}
