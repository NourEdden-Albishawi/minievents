package net.playjfg.bosses.warden;

import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.entity.ai.VanillaGoal;
import net.playjfg.bosses.core.BossGear;
import org.bukkit.Bukkit;
import org.bukkit.entity.Stray;
import org.bukkit.inventory.EntityEquipment;
import org.jetbrains.annotations.NotNull;

/** Turns a normal stray into a melee fighter that only follows the fight's targeting. */
public final class StrayGear {

    private StrayGear() {}

    /** Before it joins the world. */
    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists on 26.3+ servers
    public static void setUp(@NotNull Stray stray) {
        stray.setRemoveWhenFarAway(false); // monsters normally despawn when players walk away
        stray.setCanPickupItems(false);
        stray.setShouldBurnInDay(false);
    }

    /** After it joined the world, because strays spawn with a bow and sometimes armor. No bow = melee. */
    public static void arm(@NotNull Stray stray, @NotNull String weapon) {
        EntityEquipment equipment = stray.getEquipment();
        equipment.clear();
        equipment.setItemInMainHand(BossGear.weapon(weapon));

        // Skeletons run from sunlight and wolves, and pick their own targets. The fight picks targets instead.
        var goals = Bukkit.getMobGoals();
        goals.removeGoal(stray, VanillaGoal.RESTRICT_SUN);
        goals.removeGoal(stray, VanillaGoal.FLEE_SUN);
        goals.removeGoal(stray, VanillaGoal.AVOID_ENTITY);
        goals.removeAllGoals(stray, GoalType.TARGET);
    }
}
