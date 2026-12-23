package net.playjfg.bosses.warden.ability;

import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.warden.Frostbite;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_CHARGE, 2f, 0.7f);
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
                    boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_JUMP, 2f, 0.6f);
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
                    boss.getWorld().spawnParticle(Particle.SNOWFLAKE, boss.getLocation().add(0, 1, 0), 12, 0.6, 1, 0.6, 0.05);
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
        at.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, last ? 0.5f : 0.8f);
        at.getWorld().spawnParticle(Particle.SWEEP_ATTACK, at.clone().add(facing.clone().multiply(2)).add(0, 1.5, 0), 3, 0.6, 0.3, 0.6, 0);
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
