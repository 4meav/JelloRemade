package com.mentalfrostbyte.jello.module.impl.combat.b5;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Jello only (beta 5, B5-COMBAT): accepts party, teleport and duel requests, but only from your friends. Reads the server's
 * own "accept" button when the message has one ({@link AcceptParser}), waits "Delay" ticks like a person would, then runs
 * the command. Requests from anyone else are left for you.
 */
public class AutoAccept extends Module {
    /** The same request again within this long is ignored (servers repeat the line as a reminder). */
    private static final long REPEAT_MS = 15_000L;

    private final ConcurrentLinkedQueue<AcceptParser.Request> incoming = new ConcurrentLinkedQueue<>();
    private final List<Pending> pending = new ArrayList<>();
    private final Map<String, Long> accepted = new HashMap<>();

    private record Pending(AcceptParser.Request request, int dueTick) {
    }

    private int ticks;

    public AutoAccept() {
        super(ModuleCategory.MISC, "AutoAccept", "Accepts party, teleport and duel requests from friends");
        this.registerSetting(new BooleanSetting("Party", "Party invites", true));
        this.registerSetting(new BooleanSetting("Teleport", "Teleport requests", true));
        this.registerSetting(new BooleanSetting("Duels", "Duel requests", true));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks before accepting", 10.0F, 0.0F, 60.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Notify", "Tells you what was accepted", true));
    }

    @Override
    public void onDisable() {
        this.incoming.clear();
        this.pending.clear();
    }

    /** Netty thread: read the line, queue it for the game thread. */
    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (!(event.getPacket() instanceof ClientboundSystemChatPacket(Component content, boolean overlay)) || overlay) {
            return;
        }
        FriendManager friends = Client.getInstance().friendManager;
        if (friends == null) {
            return;
        }
        AcceptParser.Request request = AcceptParser.parse(content.getString(), clickCommands(content), friends.getAllFriends());
        if (request != null && this.wants(request.kind())) {
            this.incoming.add(request);
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        this.ticks++;
        int delay = (int) this.getNumberValueBySettingName("Delay");
        for (AcceptParser.Request request; (request = this.incoming.poll()) != null; ) {
            this.pending.add(new Pending(request, this.ticks + delay));
        }
        LocalPlayer player = mc.player;
        if (player == null || this.pending.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        this.accepted.values().removeIf(at -> now - at > REPEAT_MS);
        for (int i = 0; i < this.pending.size(); i++) {
            Pending entry = this.pending.get(i);
            if (entry.dueTick() > this.ticks) {
                continue;
            }
            this.pending.remove(i--);
            AcceptParser.Request request = entry.request();
            String key = request.kind() + ":" + request.friend().toLowerCase(java.util.Locale.ROOT);
            if (this.accepted.containsKey(key)) {
                continue;
            }
            this.accepted.put(key, now);
            player.connection.sendCommand(request.command());
            if (this.getBooleanValueFromSettingName("Notify") && Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send("AutoAccept",
                        JelloText.t("autoaccept.accepted", "Accepted {0}'s {1}", request.friend(), request.kind().label()));
            }
        }
    }

    private boolean wants(AcceptParser.Kind kind) {
        return switch (kind) {
            case PARTY -> this.getBooleanValueFromSettingName("Party");
            case TELEPORT -> this.getBooleanValueFromSettingName("Teleport");
            case DUEL -> this.getBooleanValueFromSettingName("Duels");
        };
    }

    /** Every run-command click action in the line. */
    static List<String> clickCommands(Component content) {
        List<String> commands = new ArrayList<>();
        content.visitUnbounded((Style style, String text) -> {
            if (style.getClickEvent() instanceof ClickEvent.RunCommand(String command) && !commands.contains(command)) {
                commands.add(command);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return commands;
    }
}
