package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** The boss dashes at a player and follows up with quick slashes that hit everyone in front of it. */
public final class IceRushAbility implements BossAbility {

    private static final int MAX_DASH_TICKS = 16;
    /** Players can't be hurt again within 10 ticks, so faster slashes would be wasted. */
    private static final int SLASH_TICKS = 11;

    private enum Phase { WINDUP, DASH, SLASH }

    private final BossesConfig.IceRush settings;
    private final Frostbite frostbite;
    private @Nullable UUID victim;
    private Phase phase = Phase.WINDUP;
    private int phaseTicks;
    private int slashesDone;

    public IceRushAbility(@NotNull BossesConfig.IceRush settings, @NotNull Frostbite frostbite) {
        this.settings = settings;
        this.frostbite = frostbite;
    }

    @Override public @NotNull String id() { return "ice-rush"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return settings.cooldownSeconds; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public boolean canUse(@NotNull BossFight fight) {
        return !fight.fighters(settings.range).isEmpty();
    }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        List<Player> players = fight.fighters(settings.range);
        victim = players.isEmpty() ? null : players.get(ThreadLocalRandom.current().nextInt(players.size())).getUniqueId();
        slashesDone = 0;
        enter(Phase.WINDUP);
        if (boss == null) return;
        fight.holdTarget(true); // no normal hits in between
        fight.animate("rush", 0);
        boss.getPathfinder().stopPathfinding();
        fight.fx().ring(boss.getLocation(), 5, 0.8, Math.max(3, settings.windupTicks), 0.35f, IceFx.LIGHT);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        Player target = victim(fight);
        if (boss == null || target == null) {
            cancel(fight);
            return true;
        }
        phaseTicks++;
        Vector toward = target.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
        double distance = toward.length();
        if (distance > 0.1) {
            toward.multiply(1 / distance);
            boss.setRotation(boss.getLocation().setDirection(toward).getYaw(), 0);
        }

        switch (phase) {
            case WINDUP -> {
                if (phaseTicks >= settings.windupTicks) {
                    enter(Phase.DASH);
                    fight.sound("ice-rush-dash", boss.getLocation());
                    fight.fx().puff(boss.getLocation().add(0, 0.4, 0), 8, 1.8, 0.7f, IceFx.SNOW, IceFx.ICE);
                }
            }
            case DASH -> {
                if (distance <= 2.5 || phaseTicks > MAX_DASH_TICKS) {
                    enter(Phase.SLASH);
                    phaseTicks = SLASH_TICKS; // first slash right away
                } else {
                    // Never faster than the space left, so it doesn't overshoot.
                    double speed = Math.min(Math.clamp(settings.dashSpeed, 0.1, 3), distance - 1.5);
                    boss.setVelocity(toward.multiply(speed).setY(boss.getVelocity().getY()));
                    // He slides on a trail of ice.
                    fight.ground().cover(boss.getLocation(), 1.2, 26, 4, IceFx.PACKED, IceFx.BLUE, IceFx.ICE);
                    fight.fx().puff(boss.getLocation().add(0, 0.6, 0), 2, 0.9, 0.5f, IceFx.SNOW);
                    if (phaseTicks % 3 == 0) fight.ground().spikes(boss.getLocation(), 1, 2, 2, 1, 12, IceFx.PACKED, IceFx.BLUE);
                }
            }
            case SLASH -> {
                if (phaseTicks < SLASH_TICKS) break;
                phaseTicks = 0;
                slashesDone++;
                boolean last = slashesDone >= Math.max(1, settings.slashes);
                slash(fight, boss, last);
                if (last) {
                    cancel(fight);
                    return true;
                }
                // Step after someone who backs off.
                if (distance > 2.5) boss.setVelocity(toward.multiply(0.6).setY(boss.getVelocity().getY()));
            }
        }
        return false;
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        fight.holdTarget(false);
        fight.stopAnimation("rush");
    }

    private void slash(@NotNull BossFight fight, @NotNull Mob boss, boolean last) {
        Location at = boss.getLocation();
        Vector facing = at.getDirection().setY(0);
        boss.swingMainHand();
        fight.animate(slashesDone % 2 == 1 ? "slash_a" : "slash_b", 0);
        Location chest = at.clone().add(0, boss.getHeight() * 0.45, 0);
        boolean turned = slashesDone % 2 == 0;
        fight.sound("ice-rush-slash", at, last ? 0.8 : 1);
        fight.fx().slash(chest, facing, settings.reach * 0.75, last ? 0.9 : 0.3, turned, last ? IceFx.WHITE : IceFx.GLASS);
        if (last) {
            Location end = at.clone().add(facing.clone().normalize().multiply(settings.reach * 0.6));
            fight.ground().spikes(end, 0, 2, 6, 1.8, 14, IceFx.PACKED, IceFx.BLUE);
            fight.fx().burst(end.add(0, 0.5, 0), 6, 2, IceFx.PACKED, IceFx.ICE);
        }
        for (Player player : fight.fighters(settings.reach)) {
            Vector to = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (to.lengthSquared() > 1 && to.dot(facing) < 0) continue; // behind it
            fight.hurt(player, settings.damage);
            if (last) frostbite.add(player, settings.stacks);
        }
    }

    private @Nullable Player victim(@NotNull BossFight fight) {
        for (Player player : fight.fighters(settings.range + 10)) {
            if (player.getUniqueId().equals(victim)) return player;
        }
        return null;
    }

    private void enter(@NotNull Phase next) {
        phase = next;
        phaseTicks = 0;
    }
}
