package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who killed whom, and your kills and deaths this session, from what the client is told: vanilla death messages in chat,
 * your own death, and players you saw take a hit and die. A server that words its deaths its own way only counts what
 * the client saw. It listens whether or not Kill Feed is on, so the Text panel's {kills} and {deaths} are complete.
 */
public final class KillTracker {
    /** One death: who did it (or what, "void"), with what, who died, and whether you were on either side. */
    public record Death(String killer, ItemStack weapon, String victim, boolean mine, long at) {
    }

    private record Hit(int attacker, String kind, long at) {
    }

    private static final int KEPT = 12;
    /** A second report of one death within this time is the same death. */
    private static final long SAME_DEATH_MILLIS = 4000L;
    /** A hit this long before a death counts as what caused it. */
    private static final long HIT_MILLIS = 6000L;
    private static final KillTracker INSTANCE = new KillTracker();
    private static boolean listening;

    private final List<Death> feed = new ArrayList<>();
    private final Map<String, Long> died = new HashMap<>();
    private final Map<Integer, Hit> hits = new HashMap<>();
    private int kills;
    private int deaths;
    private int streak;
    private long since = System.currentTimeMillis();
    private boolean dead;

    private KillTracker() {
    }

    public static void start() {
        if (!listening) {
            listening = true;
            EventBus.register(INSTANCE);
        }
    }

    public static int kills() {
        return INSTANCE.kills;
    }

    public static int deaths() {
        return INSTANCE.deaths;
    }

    public static int streak() {
        return INSTANCE.streak;
    }

    public static long minutes() {
        return (System.currentTimeMillis() - INSTANCE.since) / 60_000L;
    }

    /** Recent deaths, oldest first. */
    public static List<Death> feed() {
        return INSTANCE.feed;
    }

    public static void reset() {
        INSTANCE.kills = 0;
        INSTANCE.deaths = 0;
        INSTANCE.streak = 0;
        INSTANCE.since = System.currentTimeMillis();
        INSTANCE.feed.clear();
    }

    /** Set by Kill Feed: whether joining a world starts the counts again. */
    static boolean resetOnJoin = true;

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.hits.clear();
        this.died.clear();
        this.dead = false;
        if (resetOnJoin) {
            reset();
        }
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        Object packet = event.getPacket();
        Minecraft mc = Minecraft.getInstance();
        if (packet instanceof ClientboundSystemChatPacket chat) {
            if (!chat.overlay()) {
                mc.execute(() -> this.message(chat.content()));
            }
        } else if (packet instanceof ClientboundPlayerCombatKillPacket kill) {
            mc.execute(() -> this.ownDeath(kill.playerId(), kill.message()));
        } else if (packet instanceof ClientboundDamageEventPacket damage) {
            String kind = damage.sourceType().unwrapKey().map(key -> key.identifier().getPath()).orElse("");
            mc.execute(() -> this.hits.put(damage.entityId(), new Hit(damage.sourceCauseId(), kind, System.currentTimeMillis())));
        }
    }

    /** A vanilla death message ("death.…"): its arguments are the victim, then the killer when there is one. */
    private void message(Component content) {
        if (!(content.getContents() instanceof TranslatableContents text) || !text.getKey().startsWith("death.")) {
            return;
        }
        Object[] args = text.getArgs();
        if (args.length == 0) {
            return;
        }
        String victim = name(args[0]);
        String killer = args.length > 1 ? name(args[1]) : cause(text.getKey());
        this.record(killer, this.weaponOf(killer, text.getKey()), victim);
    }

    private static String name(Object argument) {
        return argument instanceof Component component ? component.getString() : String.valueOf(argument);
    }

    /** "death.attack.outOfWorld" reads as "void", "death.fell.accident.generic" as "fall". */
    private static String cause(String key) {
        if (key.contains("outOfWorld")) {
            return JelloText.t("modtext.killfeed.causeVoid", "void");
        }
        if (key.contains("fell") || key.contains("fall")) {
            return JelloText.t("modtext.killfeed.causeFall", "fall");
        }
        if (key.contains("lava")) {
            return JelloText.t("modtext.killfeed.causeLava", "lava");
        }
        if (key.contains("Fire") || key.contains("onFire") || key.contains("inFire")) {
            return JelloText.t("modtext.killfeed.causeFire", "fire");
        }
        if (key.contains("drown")) {
            return JelloText.t("modtext.killfeed.causeWater", "water");
        }
        return key.contains("explosion") ? JelloText.t("modtext.killfeed.causeBlast", "blast") : JelloText.t("modtext.killfeed.causeDied", "died");
    }

    private ItemStack weaponOf(String killer, String kind) {
        Minecraft mc = Minecraft.getInstance();
        if (kind.contains("arrow")) {
            return new ItemStack(Items.BOW);
        }
        if (kind.contains("explosion")) {
            return new ItemStack(Items.END_CRYSTAL);
        }
        if (mc.level != null && (kind.contains("player") || kind.contains("item") || kind.contains("mob"))) {
            for (Player player : mc.level.players()) {
                if (player.getScoreboardName().equals(killer)) {
                    return player.getMainHandItem().copy();
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private void ownDeath(int entity, Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || entity != mc.player.getId()) {
            return;
        }
        this.message(message);
        this.record(this.lastAttackerName(entity), ItemStack.EMPTY, mc.player.getScoreboardName());
    }

    private String lastAttackerName(int victim) {
        Minecraft mc = Minecraft.getInstance();
        Hit hit = this.hits.get(victim);
        Entity attacker = hit == null || mc.level == null || System.currentTimeMillis() - hit.at() > HIT_MILLIS
                ? null : mc.level.getEntity(hit.attacker());
        return attacker == null || attacker.getId() == victim ? JelloText.t("modtext.killfeed.causeDied", "died") : attacker.getScoreboardName();
    }

    private void record(String killer, ItemStack weapon, String victim) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long before = this.died.put(victim, now);
        if (before != null && now - before < SAME_DEATH_MILLIS) {
            return;
        }
        String me = mc.player.getScoreboardName();
        boolean victimIsMe = victim.equals(me);
        boolean killerIsMe = killer.equals(me) && !victimIsMe;
        if (killerIsMe) {
            this.kills++;
            this.streak++;
        }
        if (victimIsMe) {
            this.deaths++;
            this.streak = 0;
        }
        this.feed.add(new Death(killer, weapon, victim, killerIsMe || victimIsMe, now));
        if (this.feed.size() > KEPT) {
            this.feed.removeFirst();
        }
    }

    /** Players in sight who just died after a hit: what a server that hides its death messages still shows. */
    @EventTarget
    public void onUpdate(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        boolean nowDead = mc.player.isDeadOrDying();
        if (nowDead && !this.dead) {
            this.record(this.lastAttackerName(mc.player.getId()), ItemStack.EMPTY, mc.player.getScoreboardName());
        }
        this.dead = nowDead;
        long now = System.currentTimeMillis();
        this.hits.values().removeIf(hit -> now - hit.at() > HIT_MILLIS);
        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isDeadOrDying()) {
                continue;
            }
            Hit hit = this.hits.get(player.getId());
            if (hit == null) {
                continue;
            }
            // leave the chat message a moment to name the killer properly
            if (player.deathTime < 8) {
                continue;
            }
            Entity attacker = mc.level.getEntity(hit.attacker());
            if (attacker instanceof Player killer && killer != player) {
                ItemStack weapon = hit.kind().contains("arrow") ? new ItemStack(Items.BOW)
                        : hit.kind().contains("explosion") ? new ItemStack(Items.END_CRYSTAL) : killer.getMainHandItem().copy();
                this.record(killer.getScoreboardName(), weapon, player.getScoreboardName());
            }
        }
    }
}
