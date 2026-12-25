package net.playjfg.bosses.config;

import net.playjfg.minievents.libs.okaeri.configs.OkaeriConfig;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Comment;
import net.playjfg.minievents.libs.okaeri.configs.annotation.CustomKey;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Exclude;
import net.playjfg.minievents.libs.okaeri.configs.annotation.Header;

/** shards-reactor.yml */
@Header("The Shards Reactor: players place it, put boss armor in it and it makes shards for them.")
@Header("Its item is in custom-items.yml, its menu in config.yml and its messages in messages.yml. Changes apply on /boss reload.")
public class ReactorSettings extends OkaeriConfig {

    @Comment("shards per minute for the reactor itself and for each piece of boss armor in it")
    @CustomKey("stand-rate")
    public int standRate = 2;
    @CustomKey("helmet-rate")
    public int helmetRate = 3;
    @CustomKey("chestplate-rate")
    public int chestplateRate = 10;
    @CustomKey("leggings-rate")
    public int leggingsRate = 5;
    @CustomKey("boots-rate")
    public int bootsRate = 5;

    @CustomKey("interval-seconds")
    @Comment("how often shards are generated (rates are scaled to stay per minute)")
    public int intervalSeconds = 60;

    @CustomKey("pay-command")
    @Comment("console command that gives shards. Placeholders: %player%, %amount%")
    public String payCommand = "shards give %player% %amount%";

    @CustomKey("auto-deposit")
    @Comment({"true: pay the owner straight away while they're online (stored while offline).",
            "false: shards pile up in the reactor until the owner collects them."})
    public boolean autoDeposit = false;

    @CustomKey("max-stored")
    @Comment("the reactor stops filling up at this many shards")
    public int maxStored = 1500;

    @CustomKey("custom-look")
    @Comment({"true: it looks like a reactor. A 3D model for players with the resource pack, a simpler one made of blocks for everyone else.",
            "false: a normal armor stand."})
    public boolean customLook = true;

    @CustomKey("name-tag")
    @Comment("Above the reactor. Placeholders: <owner>, <rate>, <stored>, <max>")
    @Exclude @Text
    public String nameTag = "<gradient:#8e9aa6:#e8f4ff>Shards Reactor</gradient> <dark_gray>| <aqua><rate>/min <dark_gray>| <white><stored></white><gray>/<max>";
    @Exclude @Text
    public String placed = "<gray>Shards Reactor placed. <white>Right-click</white> it to add boss armor and collect shards.";
    @Exclude @Text
    public String collected = "<gray>Collected <aqua><amount> shards</aqua> from your Shards Reactor.";
    @CustomKey("nothing-stored")
    @Exclude @Text
    public String nothingStored = "<gray>Your Shards Reactor has nothing to collect yet.";
    @CustomKey("not-owner")
    @Exclude @Text
    public String notOwner = "<red>This Shards Reactor belongs to <white><owner></white>.";
    @CustomKey("picked-up")
    @Exclude @Text
    public String pickedUp = "<gray>You picked up the Shards Reactor. Place it wherever you like.";
    @CustomKey("wrong-item")
    @Comment("when something else is put in an armor place. Placeholder: <item>")
    @Exclude @Text
    public String wrongItem = "<red>Only the <item><red> fits there.";
}
