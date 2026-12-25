package net.playjfg.bosses.warden;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.warden.ability.IceFx;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Cold that builds up on players: slowness first, then frozen solid for a moment, then a short immunity.
 * Heat removes it. Each player's state is only touched on that player's own thread.
 */
public final class Frostbite {

    /** Ticks between updates. */
    public static final int INTERVAL = 5;
    /** The arena is split into cubes this many blocks wide, as a power of two. Each is searched for heat as a whole. */
    private static final int CUBE_BITS = 2, CUBE = 1 << CUBE_BITS;
    /** So far above and below a player's feet heat still counts. */
    private static final int HEAT_HEIGHT = 2;

    private static final Root ROOT = new Root("frostbite");

    private static final class State {
        volatile int stacks; // also read from the boss's thread
        double partial;
        long warmSince;
        boolean warming;
        boolean frozen;
        long frozenUntil;
        long immuneUntil;
        boolean frosted;
        @Nullable Piece ice;
        // The action bar as it was sent last.
        @Nullable String barText;
        int barStacks;
        Component bar = Component.empty();
    }

    private final BossFight fight;
    private final BossesConfig.FrostbiteSettings settings;
    private final double lanternPercent;
    private final Set<Material> heat = EnumSet.noneOf(Material.class);
    /** What gives off heat in each cube. Players stand close together, so most of them need the same few. */
    private final Map<Cube, Searched> cubes = new ConcurrentHashMap<>();
    private record Cube(int x, int y, int z) {}
    private record Searched(long until, @NotNull List<Block> hot) {}

    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private volatile long now;
    private volatile boolean over;
    /** Whether there's frost on their screens. */
    private volatile boolean screenFrost;
    private volatile Predicate<Location> shelter = at -> false;
    private volatile Component status = Component.empty();

    public Frostbite(@NotNull BossFight fight, @NotNull BossesConfig.FrostbiteSettings settings, double lanternPercent) {
        this.lanternPercent = Math.max(0, lanternPercent);
        this.fight = fight;
        this.settings = settings;
        this.screenFrost = fight.screenFrostPlayers() > 0;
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
        fight.sound("frostbite", player.getLocation());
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
        int chilled = states.size(), most = fight.screenFrostPlayers();
        if (chilled > most) screenFrost = false;
        else if (most > 0 && chilled <= Math.max(1, most * 2 / 3)) screenFrost = true; // not on and off all the time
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
            fight.sound("melt", player.getLocation());
            if (state.stacks <= 0) {
                player.setFreezeTicks(0);
                player.sendActionBar(Component.empty());
            }
        }
    }

    private boolean nearHeat(@NotNull Player player) {
        Location at = player.getLocation();
        if (shelter.test(at)) return true;
        int radius = Math.clamp(settings.heatRadius, 0, 6);
        int px = at.getBlockX(), py = at.getBlockY(), pz = at.getBlockZ();
        for (int x = px - radius >> CUBE_BITS; x <= px + radius >> CUBE_BITS; x++) {
            for (int z = pz - radius >> CUBE_BITS; z <= pz + radius >> CUBE_BITS; z++) {
                for (int y = py - HEAT_HEIGHT >> CUBE_BITS; y <= py + HEAT_HEIGHT >> CUBE_BITS; y++) {
                    for (Block block : hotIn(at.getWorld(), x, y, z)) {
                        if (Math.abs(block.getX() - px) <= radius && Math.abs(block.getZ() - pz) <= radius
                                && Math.abs(block.getY() - py) <= HEAT_HEIGHT && isHot(block)) return true;
                    }
                }
            }
        }
        return false;
    }

    /** Searched again every few seconds, in case someone put down a campfire. */
    private @NotNull List<Block> hotIn(@NotNull World world, int x, int y, int z) {
        Cube cube = new Cube(x, y, z);
        Searched known = cubes.get(cube);
        if (known != null && now < known.until) return known.hot;
        List<Block> hot = new ArrayList<>(0);
        for (int dx = 0; dx < CUBE; dx++) {
            for (int dz = 0; dz < CUBE; dz++) {
                for (int dy = 0; dy < CUBE; dy++) {
                    int bx = (x << CUBE_BITS) + dx, by = (y << CUBE_BITS) + dy, bz = (z << CUBE_BITS) + dz;
                    if (heat.contains(world.getType(bx, by, bz))) hot.add(world.getBlockAt(bx, by, bz));
                }
            }
        }
        // Not all of them in the same tick the next time.
        cubes.put(cube, new Searched(now + ThreadLocalRandom.current().nextInt(30, 60), hot));
        return hot;
    }

    /** It may be gone or out since the search. */
    private boolean isHot(@NotNull Block block) {
        return heat.contains(block.getType()) && (!(block.getBlockData() instanceof Lightable lightable) || lightable.isLit());
    }

    private void show(@NotNull Player player, @NotNull State state) {
        if (state.stacks <= 0) return;
        int max = Math.max(1, settings.freezeAt);
        // The frost screen overlay. Kept just under fully frozen, because vanilla deals damage at 100%.
        // It melts by itself in every tick, and the game sends each of these steps to everyone who sees the player.
        if (screenFrost) {
            int full = player.getMaxFreezeTicks() - 1;
            player.setFreezeTicks(Math.min(full, full * state.stacks / max));
            state.frosted = true;
        } else if (state.frosted) {
            state.frosted = false;
            player.setFreezeTicks(0);
        }

        String text = state.frozen ? settings.frozenText : state.warming ? settings.warmingText : settings.actionBar;
        if (text != null && !text.isBlank()) {
            // Sent again and again so it stays on screen, but it rarely changes.
            if (!text.equals(state.barText) || state.barStacks != state.stacks) {
                state.barText = text;
                state.barStacks = state.stacks;
                state.bar = MessageService.parse(text,
                        Placeholder.unparsed("stacks", String.valueOf(Math.min(state.stacks, max))),
                        Placeholder.unparsed("max", String.valueOf(max)));
            }
            player.sendActionBar(state.bar.append(status));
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
        // The ice grows up around them from their feet.
        Location at = player.getLocation();
        fight.sound("freeze", at);
        state.ice = fight.fx().lasting(at, IceFx.ICE, Pose.standing(0, 0, 0, 1.3f, 0.05f, 1.3f, new Quaternionf()))
                .to(4, Pose.standing(0, 0, 0, 1.1f, 2.1f, 1.1f, new Quaternionf()));
        fight.ground().spikes(at, 0.6, 1.6, 5, 0.9, (int) ticks(settings.freezeSeconds) - 10, IceFx.PACKED, IceFx.BLUE);
        show(player, state);
    }

    private void thaw(@NotNull Player player, @NotNull State state) {
        if (!state.frozen) return;
        state.frozen = false;
        ROOT.release(player);
        player.setFreezeTicks(0);
        Piece ice = state.ice;
        state.ice = null;
        if (ice != null) ice.remove();
        Location at = player.getLocation().add(0, 1, 0);
        fight.sound("thaw", at);
        IceFx.shatter(fight, at, 9, 1.8);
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
