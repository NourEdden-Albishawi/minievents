package net.playjfg.bosses.warden;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Cold that builds up on players: slowness first, then frozen solid for a moment, then a short immunity.
 * Heat removes it. Each player's state is only touched on that player's own thread.
 */
public final class Frostbite {

    /** Ticks between updates. */
    public static final int INTERVAL = 5;

    private static final Root ROOT = new Root("frostbite");

    private static final class State {
        volatile int stacks; // also read from the boss's thread
        double partial;
        long warmSince;
        boolean warming;
        boolean frozen;
        long frozenUntil;
        long immuneUntil;
        @Nullable BlockDisplay ice;
    }

    private final BossFight fight;
    private final BossesConfig.FrostbiteSettings settings;
    private final double lanternPercent;
    private final Set<Material> heat = EnumSet.noneOf(Material.class);
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private volatile long now;
    private volatile boolean over;
    private volatile Predicate<Location> shelter = at -> false;
    private volatile Component status = Component.empty();

    public Frostbite(@NotNull BossFight fight, @NotNull BossesConfig.FrostbiteSettings settings, double lanternPercent) {
        this.lanternPercent = Math.max(0, lanternPercent);
        this.fight = fight;
        this.settings = settings;
        for (String name : settings.heatBlocks) {
            Material material = Material.matchMaterial(name);
            if (material != null) heat.add(material);
        }
    }

    /** Adds stacks. Does nothing while the player is frozen or immune. Call on the player's thread. */
    public void add(@NotNull Player player, int amount) {
        if (over || !settings.enabled || amount <= 0 || !BossFight.canFight(player)) return;
        State state = states.computeIfAbsent(player.getUniqueId(), id -> new State());
        if (state.frozen || now < state.immuneUntil) return;

        int added = amount;
        if (BossItems.is(player.getInventory().getItemInOffHand(), BossItemType.FROST_LANTERN)) {
            // Half a stack is remembered, so two hits of +1 add one stack.
            state.partial += amount * lanternPercent / 100;
            added = (int) (state.partial + 1e-9);
            state.partial -= added;
            if (added <= 0) return;
        }
        state.stacks += added;
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_POWDER_SNOW_STEP, 1f, 0.7f);
        if (state.stacks >= Math.max(1, settings.freezeAt)) freeze(player, state);
        else show(player, state);
    }

    /** Freezes a player right away, even through immunity. Call on the player's thread. */
    public void freezeNow(@NotNull Player player) {
        if (over || !settings.enabled || !BossFight.canFight(player)) return;
        State state = states.computeIfAbsent(player.getUniqueId(), id -> new State());
        if (state.frozen) return;
        state.stacks = Math.max(1, settings.freezeAt);
        freeze(player, state);
    }

    /** Extra warm places, like lit braziers. Checked on each player's own thread. */
    public void setShelter(@NotNull Predicate<Location> shelter) {
        this.shelter = shelter;
    }

    /** Text added after the Frostbite action bar, so another one doesn't fight over the same line. */
    public void setStatus(@NotNull Component status) {
        this.status = status.equals(Component.empty()) ? status : Component.text("   ").append(status);
    }

    /** Whether this player's action bar is showing Frostbite right now. */
    public boolean isShowing(@NotNull Player player) {
        State state = states.get(player.getUniqueId());
        return state != null && state.stacks > 0;
    }

    /** Boss thread, every {@link #INTERVAL} ticks. */
    void tick(long ticks) {
        now = ticks;
        for (Map.Entry<UUID, State> entry : states.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) {
                states.remove(entry.getKey()); // logged out: the freeze is never saved, so nothing to undo
                continue;
            }
            player.getScheduler().run(fight.plugin(), t -> update(player, entry.getValue()), null);
        }
    }

    /** The fight is over: thaw everyone. */
    void clearAll() {
        over = true;
        if (!fight.plugin().isEnabled()) return;
        for (Map.Entry<UUID, State> entry : states.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) player.getScheduler().run(fight.plugin(), t -> clear(player, entry.getValue()), null);
        }
    }

    // ---- On the player's thread ----

    private void update(@NotNull Player player, @NotNull State state) {
        if (over || !BossFight.canFight(player) || !inArena(player)) {
            clear(player, state);
            return;
        }
        if (state.frozen) {
            if (now < state.frozenUntil) {
                show(player, state);
                return;
            }
            thaw(player, state);
            state.stacks = 0;
            state.immuneUntil = now + ticks(settings.immunitySeconds);
        }
        if (state.stacks <= 0) {
            // A remembered half stack has to survive until the next hit.
            if (now >= state.immuneUntil && state.partial <= 0) states.remove(player.getUniqueId(), state);
            return;
        }
        warm(player, state);
        show(player, state);
    }

    private boolean inArena(@NotNull Player player) {
        Location spawn = fight.getAnchorLocation();
        double radius = Math.max(16, fight.settings().boss().barRadius);
        return player.getWorld().equals(spawn.getWorld()) && player.getLocation().distanceSquared(spawn) <= radius * radius;
    }

    /** One stack melts for every heat-seconds-per-stack spent near heat. Stepping away resets the timer. */
    private void warm(@NotNull Player player, @NotNull State state) {
        if (now % (INTERVAL * 2) != 0) return;
        if (!nearHeat(player)) {
            state.warming = false;
            return;
        }
        if (!state.warming) {
            state.warming = true;
            state.warmSince = now;
        } else if (now - state.warmSince >= ticks(settings.heatSecondsPerStack)) {
            state.warmSince = now;
            state.stacks--;
            player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.4f, 1.6f);
            if (state.stacks <= 0) {
                player.setFreezeTicks(0);
                player.sendActionBar(Component.empty());
            }
        }
    }

    private boolean nearHeat(@NotNull Player player) {
        if (shelter.test(player.getLocation())) return true;
        int radius = Math.clamp(settings.heatRadius, 0, 6);
        Block center = player.getLocation().getBlock();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -2; y <= 2; y++) {
                    Block block = center.getRelative(x, y, z);
                    if (!heat.contains(block.getType())) continue;
                    if (!(block.getBlockData() instanceof Lightable lightable) || lightable.isLit()) return true;
                }
            }
        }
        return false;
    }

    private void show(@NotNull Player player, @NotNull State state) {
        if (state.stacks <= 0) return;
        int max = Math.max(1, settings.freezeAt);
        // The frost screen overlay. Kept just under fully frozen, because vanilla deals damage at 100%.
        int full = player.getMaxFreezeTicks() - 1;
        player.setFreezeTicks(Math.min(full, full * state.stacks / max));

        String text = state.frozen ? settings.frozenText : state.warming ? settings.warmingText : settings.actionBar;
        if (text != null && !text.isBlank()) {
            player.sendActionBar(MessageService.parse(text,
                    Placeholder.unparsed("stacks", String.valueOf(Math.min(state.stacks, max))),
                    Placeholder.unparsed("max", String.valueOf(max))).append(status));
        }
        if (settings.slownessAt > 0 && state.stacks >= settings.slownessAt) {
            PotionEffect current = player.getPotionEffect(PotionEffectType.SLOWNESS);
            if (current == null || current.getAmplifier() == 0 && current.getDuration() < 15) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0, true, false, true));
            }
        }
    }

    private void freeze(@NotNull Player player, @NotNull State state) {
        state.frozen = true;
        state.partial = 0;
        state.warming = false;
        state.frozenUntil = now + ticks(settings.freezeSeconds);
        ROOT.hold(player);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.8f);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_GLASS_PLACE, 1f, 0.6f);
        if (fight.settings().visuals().enabled) {
            Location at = player.getLocation();
            at.setYaw(0);
            at.setPitch(0);
            state.ice = fight.spawnTracked(at, BlockDisplay.class, display -> {
                display.setBlock(Material.ICE.createBlockData());
                display.setTransformationMatrix(new Matrix4f().scale(1.1f, 2.1f, 1.1f).translate(-0.5f, 0, -0.5f));
            });
        }
        show(player, state);
    }

    private void thaw(@NotNull Player player, @NotNull State state) {
        if (!state.frozen) return;
        state.frozen = false;
        ROOT.release(player);
        player.setFreezeTicks(0);
        BlockDisplay ice = state.ice;
        state.ice = null;
        if (ice != null) fight.removeLater(ice, 0);
        Location at = player.getLocation().add(0, 1, 0);
        at.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 1.1f);
        at.getWorld().spawnParticle(Particle.BLOCK, at, 30, 0.4, 0.7, 0.4, Material.ICE.createBlockData());
    }

    private void clear(@NotNull Player player, @NotNull State state) {
        thaw(player, state);
        if (state.stacks > 0) player.setFreezeTicks(0);
        state.stacks = 0;
        states.remove(player.getUniqueId(), state);
    }

    private static long ticks(double seconds) {
        return Math.round(Math.max(0, seconds) * 20);
    }
}
