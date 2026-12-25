package net.playjfg.bosses.warden.ability;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.playjfg.bosses.config.BossesConfig;
import net.playjfg.bosses.core.BossAbility;
import net.playjfg.bosses.core.BossFight;
import net.playjfg.bosses.core.fx.Ground;
import net.playjfg.bosses.core.fx.Look;
import net.playjfg.bosses.core.fx.Orbit;
import net.playjfg.bosses.core.fx.Piece;
import net.playjfg.bosses.core.fx.Pose;
import net.playjfg.bosses.item.BossItemType;
import net.playjfg.bosses.item.BossItems;
import net.playjfg.bosses.warden.Frostbite;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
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
    private final List<Piece> shell = new ArrayList<>();
    private @Nullable Orbit stars;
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
        fight.roar();
        fight.ground().cover(at, 11, SEAL_TICKS + 160, 90, IceFx.SNOW, IceFx.SNOW, IceFx.PACKED);
        placeBraziers(fight, at);
        frostbite.setShelter(this::isWarm);
        seal(fight, boss);
    }

    @Override
    public boolean tick(@NotNull BossFight fight, int ticks) {
        Mob boss = fight.boss();
        if (boss == null) return true;
        phaseTicks++;
        return switch (phase) {
            case SEAL -> {
                if (phaseTicks < SEAL_TICKS - 8) drawIn(fight, boss);
                // The fires only start burning down once the cold begins.
                if (phaseTicks >= SEAL_TICKS) {
                    fight.sound("absolute-zero-cold", boss.getLocation());
                    IceFx.nova(fight, boss.getLocation(), 14);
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
                Location spot = Ground.at(center.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), 3, 5);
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

    /** The cold from all around is drawn into him. */
    private static void drawIn(@NotNull BossFight fight, @NotNull Mob boss) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location middle = boss.getLocation().add(0, boss.getHeight() * 0.5, 0);
        for (int i = 0; i < 2; i++) {
            double angle = random.nextDouble(Math.PI * 2), distance = random.nextDouble(6, 11);
            Location from = middle.clone().add(Math.cos(angle) * distance, random.nextDouble(-1.5, 3), Math.sin(angle) * distance);
            fight.fx().fly(from, middle, 10, (float) random.nextDouble(0.25, 0.6), random.nextBoolean() ? IceFx.SNOW : IceFx.PACKED);
        }
    }

    /** Ice closes around the boss. */
    private void seal(@NotNull BossFight fight, @NotNull Mob boss) {
        float width = (float) boss.getWidth() * 1.5f, height = (float) boss.getHeight() * 1.05f;
        Location at = boss.getLocation();
        grow(fight, at, IceFx.ICE, new Vector3f(), new Quaternionf(), width, height);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            float angle = (float) (Math.PI * 2 / 8 * i);
            // Shards leaning outward around the base.
            Quaternionf lean = new Quaternionf().rotateY(angle).rotateX((float) random.nextDouble(0.25, 0.6));
            Vector3f foot = new Quaternionf().rotateY(angle).transform(new Vector3f(0, -0.2f, width * 0.55f));
            grow(fight, at, i % 2 == 0 ? IceFx.PACKED : IceFx.BLUE, foot, lean, width * 0.3f, height * (float) random.nextDouble(0.4, 0.75));
        }
    }

    private void grow(@NotNull BossFight fight, @NotNull Location at, @NotNull Look look, @NotNull Vector3f foot,
                      @NotNull Quaternionf lean, float width, float height) {
        shell.add(fight.fx().lasting(at, look, Pose.standing(foot.x, foot.y, foot.z, width, 0.01f, width, lean))
                .to(SEAL_TICKS - 10, Pose.standing(foot.x, foot.y, foot.z, width, height, width, lean)));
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
        if (wave > 0 && phaseTicks % wave == 1 && guards.enabled() && guards.canUse(fight)) {
            fight.sound(guards.sound(), boss.getLocation());
            guards.start(fight);
        }
        blizzard(fight, boss.getLocation());

        if (phaseTicks % 5 == 0) {
            for (Player player : fight.targets(settings.range)) {
                Location spot = player.getLocation();
                if (!isWarm(spot)) IceFx.gust(fight, spot, 2, 4.5);
            }
        }
        int coldEvery = Math.max(1, (int) Math.round(settings.coldSecondsPerStack * 20));
        boolean bite = phaseTicks % coldEvery == 0;
        Component status = phaseTicks % 10 == 1 ? status((left + 19) / 20) : null;
        if (status != null) frostbite.setStatus(status);
        if (!bite && status == null) return false;
        for (Player player : fight.fighters(settings.range)) {
            if (bite && !isWarm(player.getLocation())) frostbite.add(player, 1);
            if (status != null && !frostbite.isShowing(player)) player.sendActionBar(status);
        }
        return false;
    }

    /** Next to a brazier that's burning. Any thread. */
    private boolean isWarm(@NotNull Location spot) {
        for (Brazier brazier : braziers) {
            if (brazier.warms(spot)) return true;
        }
        return false;
    }

    /** The storm around him: waves of cold, hail, and ice that grows everywhere. */
    private void blizzard(@NotNull BossFight fight, @NotNull Location at) {
        if (phaseTicks % 40 == 0) {
            fight.sound("absolute-zero-wind", at);
            fight.fx().ring(at, 2, 13, 20, 0.45f, IceFx.LIGHT);
            fight.ground().spikes(at, 3, 12, 6, 2, 30, IceFx.PACKED, IceFx.BLUE);
        }
        if (phaseTicks % 30 == 15) fight.ground().rain(at, 13, 12, 26, 0.14f, 0.7f, 8, IceFx.PACKED, IceFx.ICE, IceFx.SNOW);
        if (phaseTicks % 100 == 60) fight.ground().cover(at, 11, 90, 50, IceFx.SNOW, IceFx.SNOW, IceFx.PACKED);
    }

    private @NotNull Component status(int secondsLeft) {
        if (settings.actionBar == null || settings.actionBar.isBlank()) return Component.empty();
        return MessageService.parse(settings.actionBar,
                Placeholder.unparsed("time", String.valueOf(secondsLeft)),
                Placeholder.unparsed("lit", String.valueOf(lit())),
                Placeholder.unparsed("total", String.valueOf(braziers.size())));
    }

    private int lit() {
        int lit = 0;
        for (Brazier brazier : braziers) {
            if (brazier.isLit()) lit++;
        }
        return lit;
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
        fight.sound("ultimate-beaten");
        fight.stopAnimation("seal");
        fight.animate("stun", 0);
        stars = new Orbit(fight.fx(), boss.getLocation(), Look.item(new ItemStack(Material.NETHER_STAR)), 4, 0.6f, 0.6f, 0.6f);
        enter(Phase.STUN);
    }

    private boolean tickStun(@NotNull BossFight fight, @NotNull Mob boss) {
        Orbit dizzy = stars;
        if (dizzy != null && phaseTicks % 2 == 0) {
            dizzy.update(boss.getLocation(), phaseTicks * 0.17, boss.getWidth() * 0.8, boss.getHeight() + 0.4 + 0.15 * Math.sin(phaseTicks * 0.2), 2);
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
        fight.sound("ultimate-unbeaten");
        fight.fx().ring(boss.getLocation(), 1, 20, 14, 0.9f, IceFx.WHITE);
        IceFx.nova(fight, boss.getLocation(), 16);
        for (Player player : fight.fighters(settings.range)) frostbite.freezeNow(player);
        finish(fight);
    }

    /** Back to normal fighting, now enraged. */
    private void finish(@NotNull BossFight fight) {
        fight.stopAnimation("seal");
        fight.stopAnimation("stun");
        removeStars();
        fight.setDamageMultiplier(1);
        fight.freeze(false);
        BossesConfig.Enrage enrage = settings.enrage;
        fight.enrage(enrage.cooldownPercent, enrage.gapPercent, enrage.speedMultiplier);
        fight.announce(enrage.message, TagResolver.empty());
    }

    private void breakIce(@NotNull BossFight fight, @NotNull Mob boss) {
        Location middle = boss.getLocation().add(0, boss.getHeight() / 2, 0);
        fight.sound("absolute-zero-break", middle);
        fight.fx().flash(middle, (float) boss.getHeight() * 1.1f, IceFx.ICE, IceFx.WHITE);
        IceFx.shatter(fight, middle, 26, 5);
        cleanUp();
    }

    private void removeStars() {
        Orbit dizzy = stars;
        stars = null;
        if (dizzy != null) dizzy.remove();
    }

    private void cleanUp() {
        removeStars();
        for (Piece piece : shell) piece.remove();
        shell.clear();
        for (Brazier brazier : braziers) brazier.remove();
        braziers.clear();
        frostbite.setStatus(Component.empty());
        frostbite.setShelter(spot -> false);
    }

    @Override
    public void cancel(@NotNull BossFight fight) {
        cleanUp();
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
