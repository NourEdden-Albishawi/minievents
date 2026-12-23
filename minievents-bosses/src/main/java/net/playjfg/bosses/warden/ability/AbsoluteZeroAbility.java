package net.playjfg.bosses.warden.ability;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.DisplayFx;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.warden.Frostbite;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Warden's ultimate. It seals itself in ice while the cold builds Frostbite on everyone who isn't next to
 * a lit brazier. Players keep the fires going with Embers or coal until the time is up.
 */
public final class AbsoluteZeroAbility implements BossAbility {

    /** The boss freezes over for this long before the cold starts. */
    private static final int SEAL_TICKS = 40;

    private enum Phase { SEAL, COLD, STUN }

    private final BossesConfig.AbsoluteZero settings;
    private final Frostbite frostbite;
    private final BossAbility guards;
    /** Read from players' threads too. */
    private final List<Brazier> braziers = new CopyOnWriteArrayList<>();
    private final List<BlockDisplay> shell = new ArrayList<>();
    private Phase phase = Phase.SEAL;
    private int phaseTicks;

    public AbsoluteZeroAbility(@NotNull BossesConfig.FrostWarden config, @NotNull Frostbite frostbite) {
        this.settings = config.absoluteZero;
        this.frostbite = frostbite;
        this.guards = new FrozenGuardAbility(config.abilities.frozenGuard, config.hud.slaveNameTag);
    }

    @Override public @NotNull String id() { return "absolute-zero"; }
    @Override public boolean enabled() { return settings.enabled; }
    @Override public int cooldownSeconds() { return 0; }
    @Override public @Nullable String message() { return settings.message; }

    @Override
    public void start(@NotNull BossFight fight) {
        Mob boss = fight.boss();
        if (boss == null) return;
        enter(Phase.SEAL);
        fight.animate("seal", 0);
        fight.freeze(true);
        fight.setInvulnerable(true);
        Location at = boss.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_WARDEN_ROAR, 3f, 0.6f);
        at.getWorld().playSound(at, Sound.ENTITY_BREEZE_INHALE, 3f, 0.5f);

        placeBraziers(fight, at);
        frostbite.setShelter(spot -> braziers.stream().anyMatch(brazier -> brazier.warms(spot)));
        seal(fight, boss);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;
        phaseTicks++;
        return switch (phase) {
            case SEAL -> {
                // The fires only start burning down once the cold begins.
                if (phaseTicks >= SEAL_TICKS) {
                    if (braziers.isEmpty()) survived(fight, boss); // nowhere to put them, so it wouldn't be fair
                    else enter(Phase.COLD);
                }
                yield false;
            }
            case COLD -> tickCold(fight, boss);
            case STUN -> tickStun(fight, boss);
        };
    }

    // ---- Setup ----

    private void placeBraziers(@NotNull BossFight fight, @NotNull Location center) {
        int count = Math.max(1, settings.brazierCount);
        // Fixed spots from /boss setpoint win over random ones.
        List<Location> fixed = new ArrayList<>(fight.fixedPoints("brazier"));
        Collections.shuffle(fixed);
        for (Location spot : fixed) {
            if (braziers.size() >= count) return;
            add(fight, spot);
        }
        if (!fixed.isEmpty() && !braziers.isEmpty()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        double min = Math.max(2, settings.minDistance), max = Math.max(min + 0.1, settings.maxDistance);
        double turn = random.nextDouble(Math.PI * 2);
        for (int i = 0; i < count; i++) {
            for (int attempt = 0; attempt < 10; attempt++) {
                double angle = turn + Math.PI * 2 / count * i + random.nextDouble(-0.4, 0.4);
                double distance = random.nextDouble(min, max);
                Location spot = IceFx.ground(center.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), 3, 5);
                if (spot != null && add(fight, spot)) break;
            }
        }
    }

    private boolean add(@NotNull BossFight fight, @NotNull Location spot) {
        Brazier brazier = Brazier.place(fight, settings, spot);
        if (brazier == null) return false;
        braziers.add(brazier);
        return true;
    }

    /** Ice closes around the boss. */
    private void seal(@NotNull BossFight fight, @NotNull Mob boss) {
        if (!fight.settings().visuals().enabled) return;
        float width = (float) boss.getWidth() * 1.5f, height = (float) boss.getHeight() * 1.05f;
        Location at = boss.getLocation();
        at.setYaw(0);
        at.setPitch(0);
        grow(fight, at, Material.ICE, new Vector3f(), new Quaternionf(), width, height);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            float angle = (float) (Math.PI * 2 / 8 * i);
            // Shards leaning outward around the base.
            Quaternionf lean = new Quaternionf().rotateY(angle).rotateX((float) random.nextDouble(0.25, 0.6));
            Vector3f foot = new Quaternionf().rotateY(angle).transform(new Vector3f(0, -0.2f, width * 0.55f));
            grow(fight, at, i % 2 == 0 ? Material.PACKED_ICE : Material.BLUE_ICE, foot, lean,
                    width * 0.3f, height * (float) random.nextDouble(0.4, 0.75));
        }
    }

    private void grow(@NotNull BossFight fight, @NotNull Location at, @NotNull Material block, @NotNull Vector3f foot,
                      @NotNull Quaternionf lean, float width, float height) {
        BlockDisplay piece = fight.spawnTracked(at, BlockDisplay.class, d -> {
            d.setBlock(block.createBlockData());
            d.setTransformation(pillar(foot, lean, width, 0.01f));
        });
        if (piece == null) return;
        shell.add(piece);
        piece.getScheduler().runDelayed(fight.plugin(), t -> DisplayFx.animate(piece, SEAL_TICKS - 10, pillar(foot, lean, width, height)), null, 2L);
    }

    /** A block stretched into a pillar whose bottom center stands on foot. */
    private static @NotNull Transformation pillar(@NotNull Vector3f foot, @NotNull Quaternionf lean, float width, float height) {
        Vector3f corner = lean.transform(new Vector3f(-width / 2, 0, -width / 2)).add(foot);
        return new Transformation(corner, new Quaternionf(lean), new Vector3f(width, height, width), new Quaternionf());
    }

    // ---- The cold ----

    private boolean tickCold(@NotNull BossFight fight, @NotNull Mob boss) {
        for (Brazier brazier : braziers) {
            if (!brazier.tick(phaseTicks)) continue;
            int lit = lit();
            if (lit > 0) fight.announce(settings.brazierOut, Placeholder.unparsed("lit", String.valueOf(lit)));
        }
        if (lit() == 0) {
            failed(fight, boss);
            return true;
        }
        int left = Math.max(1, settings.durationSeconds) * 20 - phaseTicks;
        if (left <= 0) {
            survived(fight, boss);
            return false;
        }

        int wave = settings.guardWaveSeconds * 20;
        if (wave > 0 && phaseTicks % wave == 1 && guards.enabled() && guards.canUse(fight)) guards.start(fight);

        int coldEvery = Math.max(1, (int) Math.round(settings.coldSecondsPerStack * 20));
        boolean bite = phaseTicks % coldEvery == 0, snow = phaseTicks % 5 == 0, bar = phaseTicks % 10 == 1;
        if (!bite && !snow && !bar) return false;

        Component status = bar ? status((left + 19) / 20) : null;
        if (status != null) frostbite.setStatus(status);
        for (Player player : fight.fighters(settings.range)) {
            boolean warm = braziers.stream().anyMatch(brazier -> brazier.warms(player.getLocation()));
            if (bite && !warm) frostbite.add(player, 1);
            if (snow) player.spawnParticle(Particle.SNOWFLAKE, player.getLocation().add(0, 2, 0), warm ? 4 : 25, 5, 2, 5, 0.08);
            if (status != null && !frostbite.isShowing(player)) player.sendActionBar(status);
        }
        if (phaseTicks % 40 == 0) boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_IDLE_AIR, 2f, 0.5f);
        return false;
    }

    private @NotNull Component status(int secondsLeft) {
        if (settings.actionBar == null || settings.actionBar.isBlank()) return Component.empty();
        return MessageService.parse(settings.actionBar,
                Placeholder.unparsed("time", String.valueOf(secondsLeft)),
                Placeholder.unparsed("lit", String.valueOf(lit())),
                Placeholder.unparsed("total", String.valueOf(braziers.size())));
    }

    private int lit() {
        return (int) braziers.stream().filter(Brazier::isLit).count();
    }

    /** A player right-clicked something. Uses one fuel item if it was a brazier that can take it. */
    public void interact(@NotNull Player player, @NotNull Entity entity) {
        for (Brazier brazier : braziers) {
            if (!brazier.owns(entity)) continue;
            ItemStack held = player.getInventory().getItemInMainHand();
            if (!isFuel(held) || !brazier.refuel()) return;
            if (player.getGameMode() != GameMode.CREATIVE) {
                held.subtract();
                player.getInventory().setItemInMainHand(held);
            }
            return;
        }
    }

    private boolean isFuel(@NotNull ItemStack item) {
        if (item.isEmpty()) return false;
        BossItemType type = BossItems.typeOf(item);
        if (type != null) return type == BossItemType.FROST_EMBER;
        for (String name : settings.fuel) {
            if (item.getType() == Material.matchMaterial(name)) return true;
        }
        return false;
    }

    // ---- Endings ----

    private void survived(@NotNull BossFight fight, @NotNull Mob boss) {
        breakIce(fight, boss);
        fight.setInvulnerable(false);
        fight.setDamageMultiplier(Math.max(0, settings.stunDamagePercent) / 100.0);
        fight.announce(settings.survived, TagResolver.empty());
        fight.stopAnimation("seal");
        fight.animate("stun", 0);
        enter(Phase.STUN);
    }

    private boolean tickStun(@NotNull BossFight fight, @NotNull Mob boss) {
        if (phaseTicks % 4 == 0) {
            // Dizzy sparks circling its head.
            Location head = boss.getLocation().add(0, boss.getHeight() + 0.3, 0);
            for (int i = 0; i < 3; i++) {
                double angle = phaseTicks * 0.3 + Math.PI * 2 / 3 * i;
                head.getWorld().spawnParticle(Particle.WAX_OFF, head.clone().add(Math.cos(angle), 0, Math.sin(angle)), 1, 0, 0, 0, 0);
            }
        }
        if (phaseTicks < Math.max(1, settings.stunSeconds) * 20) return false;
        finish(fight);
        return true;
    }

    private void failed(@NotNull BossFight fight, @NotNull Mob boss) {
        breakIce(fight, boss);
        fight.setInvulnerable(false);
        fight.heal(fight.maxHealth() * Math.max(0, settings.healPercent) / 100.0);
        fight.announce(settings.failed, Placeholder.unparsed("heal", trim(settings.healPercent)));
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 2f, 0.6f);
        for (Player player : fight.fighters(settings.range)) frostbite.freezeNow(player);
        finish(fight);
    }

    /** Back to normal fighting, now enraged. */
    private void finish(@NotNull BossFight fight) {
        fight.stopAnimation("seal");
        fight.stopAnimation("stun");
        fight.setDamageMultiplier(1);
        fight.freeze(false);
        BossesConfig.Enrage enrage = settings.enrage;
        fight.enrage(enrage.cooldownPercent, enrage.gapPercent, enrage.speedMultiplier);
        fight.announce(enrage.message, TagResolver.empty());
    }

    private void breakIce(@NotNull BossFight fight, @NotNull Mob boss) {
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        middle.getWorld().playSound(middle, Sound.BLOCK_GLASS_BREAK, 3f, 0.5f);
        middle.getWorld().spawnParticle(Particle.BLOCK, middle, 100, 1.2, 2, 1.2, Material.PACKED_ICE.createBlockData());
        DisplayFx.debris(fight, middle, Material.PACKED_ICE.createBlockData(), 16, 4);
        cleanUp(fight);
    }

    private void cleanUp(@NotNull BossFight fight) {
        for (BlockDisplay piece : shell) fight.removeLater(piece, 0);
        shell.clear();
        for (Brazier brazier : braziers) brazier.remove();
        braziers.clear();
        frostbite.setStatus(Component.empty());
        frostbite.setShelter(spot -> false);
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        cleanUp(fight);
        fight.stopAnimation("seal");
        fight.stopAnimation("stun");
        fight.setDamageMultiplier(1);
        fight.setInvulnerable(false);
        fight.freeze(false);
    }

    private void enter(@NotNull Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private static @NotNull String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
