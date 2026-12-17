package net.playjfg.koth.item;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.playjfg.koth.config.KothConfig;
import net.playjfg.minievents.api.message.MessageService;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Right-click uses of KoTH items: Summoner, Conqueror's Ration, Hillflare and Bounty Horn.
 * Also stops KoTH items being placed as blocks, which would lose their tags.
 */
public final class KothItemListener implements Listener {

    /** Marks our flare rockets so their explosion never hurts anyone. */
    private static final NamespacedKey HILLFLARE_ROCKET = new NamespacedKey("koth", "hillflare");

    private final Supplier<KothConfig> config;
    private final KothItems items;
    private final KothSummonerMenu summonerMenu;
    private final BountyBoostService bounty;

    /** When each player may use the item again (epoch millis). Cleared on quit. */
    private final Map<UUID, Long> rationReadyAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> flareReadyAt = new ConcurrentHashMap<>();

    public KothItemListener(@NotNull Supplier<KothConfig> config, @NotNull KothItems items,
                            @NotNull KothSummonerMenu summonerMenu, @NotNull BountyBoostService bounty) {
        this.config = config;
        this.items = items;
        this.summonerMenu = summonerMenu;
        this.bounty = bounty;
    }

    // Not ignoreCancelled: right-clicking air arrives already "cancelled" by Bukkit.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (event.useItemInHand() == Event.Result.DENY || event.getHand() == null) return;

        KothItemType type = KothItems.typeOf(event.getItem());
        if (type == null) return;
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();

        switch (type) {
            case KOTH_SUMMONER -> summonerMenu.open(player, hand);
            case CONQUEROR_RATION -> eatRation(player, hand);
            case HILLFLARE -> fireHillflare(player, hand);
            case BOUNTY_HORN -> blowHorn(player, hand);
            default -> {
                return; // passive items keep their vanilla right-click (placing is blocked below)
            }
        }
        // Stop the vanilla use too: eating the carrot, launching the rocket, the horn sound.
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(@NotNull BlockPlaceEvent event) {
        if (KothItems.typeOf(event.getItemInHand()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlareDamage(@NotNull EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Firework rocket
                && rocket.getPersistentDataContainer().has(HILLFLARE_ROCKET)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        rationReadyAt.remove(id);
        flareReadyAt.remove(id);
    }

    // ---- Items ----

    private void eatRation(@NotNull Player player, @NotNull EquipmentSlot hand) {
        KothConfig.ItemOptions options = config.get().itemOptions;
        if (onCooldown(player, rationReadyAt, options.rationCooldownSeconds)) return;

        ItemStack ration = player.getInventory().getItem(hand);
        int left = items.rationCharges(ration) - 1;
        if (left <= 0) {
            consumeOne(player, hand);
        } else {
            items.setRationCharges(ration, left);
            player.getInventory().setItem(hand, ration);
        }

        player.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION, Math.max(1, options.rationSaturationSeconds) * 20, 0));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Math.max(1, options.rationSpeedSeconds) * 20, 0));
        player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 1f, 1f);
        MessageService.send(player, config.get().itemMessages.rationUsed,
                Placeholder.unparsed("charges", String.valueOf(Math.max(0, left))));
    }

    private void fireHillflare(@NotNull Player player, @NotNull EquipmentSlot hand) {
        if (onCooldown(player, flareReadyAt, config.get().itemOptions.hillflareCooldownSeconds)) return;
        consumeOne(player, hand);

        Location at = player.getLocation();
        at.getWorld().spawn(at, Firework.class, rocket -> {
            rocket.getPersistentDataContainer().set(HILLFLARE_ROCKET, PersistentDataType.BYTE, (byte) 1);
            var meta = rocket.getFireworkMeta();
            meta.setPower(2);
            meta.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.BALL_LARGE)
                    .withColor(Color.ORANGE, Color.YELLOW)
                    .withFade(Color.WHITE)
                    .withFlicker().withTrail().build());
            meta.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.STAR)
                    .withColor(Color.RED)
                    .withFade(Color.ORANGE)
                    .withTrail().build());
            rocket.setFireworkMeta(meta);
        });
        MessageService.broadcast(config.get().itemMessages.hillflare, Placeholder.unparsed("player", player.getName()));
    }

    private void blowHorn(@NotNull Player player, @NotNull EquipmentSlot hand) {
        KothConfig settings = config.get();
        Duration duration = Duration.ofMinutes(Math.max(1, settings.itemOptions.bountyHornMinutes));
        if (!bounty.tryActivate(duration)) {
            MessageService.send(player, settings.itemMessages.bountyHornActive,
                    Placeholder.unparsed("duration", BountyBoostService.format(bounty.remainingMillis())));
            return;
        }
        consumeOne(player, hand);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 4f, 1f);
        MessageService.broadcast(settings.itemMessages.bountyHorn, Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("duration", BountyBoostService.format(duration.toMillis())));
    }

    // ---- Helpers ----

    /** True (and tells the player) if they must still wait. Otherwise starts a new cooldown. */
    private boolean onCooldown(@NotNull Player player, @NotNull Map<UUID, Long> readyAt, int seconds) {
        long now = System.currentTimeMillis();
        long ready = readyAt.getOrDefault(player.getUniqueId(), 0L);
        if (ready > now) {
            long wait = (ready - now + 999) / 1000;
            MessageService.send(player, config.get().itemMessages.cooldown, Placeholder.unparsed("seconds", String.valueOf(wait)));
            return true;
        }
        readyAt.put(player.getUniqueId(), now + Math.max(0, seconds) * 1000L);
        return false;
    }

    private static void consumeOne(@NotNull Player player, @NotNull EquipmentSlot hand) {
        ItemStack held = player.getInventory().getItem(hand);
        held.setAmount(held.getAmount() - 1);
        player.getInventory().setItem(hand, held.getAmount() > 0 ? held : null);
    }
}
