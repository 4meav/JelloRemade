package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * VisualRange (lane VISX): tells you when players come into or leave your render distance, in chat and as a Jello
 * notification, with an optional ping. "Players" filters by the friend list ({@link FriendManager}); bots
 * ({@code BotManager}) and you are ignored.
 * <p>The players already loaded when the module is enabled, when a level loads, or in the first second after it
 * loads, are taken as the starting set and not announced (no flood on join or dimension change).
 */
public class VisualRange extends Module {
    /** Ticks after a level change during which arrivals only fill the starting set. */
    private static final int SETTLE_TICKS = 20;

    private final ModeSetting players;
    private final BooleanSetting leave;
    private final BooleanSetting chat;
    private final BooleanSetting notification;
    private final BooleanSetting sound;
    /** Players in range, by UUID, with the name to use once they are gone. */
    private final Map<UUID, String> inRange = new HashMap<>();
    private ClientLevel level;
    private int settle;

    public VisualRange() {
        super(ModuleCategory.MISC, "VisualRange", "Tells you when players enter or leave render distance");
        this.registerSetting(this.players = new ModeSetting("Players", "Which players to report", "All", "All", "No friends", "Friends only"));
        this.registerSetting(this.leave = new BooleanSetting("Leave", "Also report players leaving", true));
        this.registerSetting(this.chat = new BooleanSetting("Chat", "Also write it in chat", false));
        this.registerSetting(this.notification = new BooleanSetting("Notification", "Report it (where: Notifier's Visual range setting)", true));
        this.registerSetting(this.sound = new BooleanSetting("Sound", "Play a ping", false));
    }

    @Override
    public void onEnable() {
        this.inRange.clear();
        this.level = null;
    }

    @Override
    public void onDisable() {
        this.inRange.clear();
    }

    /** UUIDs currently counted as in range (dev check). */
    public Map<UUID, String> inRange() {
        return this.inRange;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        ClientLevel now = mc.level;
        if (now == null || mc.player == null) {
            return;
        }
        if (now != this.level) {
            this.level = now;
            this.inRange.clear();
            this.settle = SETTLE_TICKS;
        }
        boolean quiet = this.settle > 0;
        if (quiet) {
            this.settle--;
        }

        Map<UUID, String> seen = new HashMap<>();
        for (Player player : now.players()) {
            if (player == mc.player || EspTargets.isBot(player) || !this.wanted(player)) {
                continue;
            }
            String name = player.getName().getString();
            seen.put(player.getUUID(), name);
            if (this.inRange.put(player.getUUID(), name) == null && !quiet) {
                this.report(name, true, "§a");
            }
        }
        this.inRange.entrySet().removeIf(entry -> {
            if (seen.containsKey(entry.getKey())) {
                return false;
            }
            if (this.leave.getCurrentValue()) {
                this.report(entry.getValue(), false, "§c");
            }
            return true;
        });
    }

    private boolean wanted(Player player) {
        String mode = this.players.getCurrentValue();
        if ("All".equals(mode)) {
            return true;
        }
        FriendManager friends = Client.getInstance().friendManager;
        boolean friend = friends != null && friends.isFriend(player);
        return "Friends only".equals(mode) == friend;
    }

    private void report(String name, boolean entered, String colour) {
        String verb = entered ? JelloText.t("modtext.visualrange.entered", "entered") : JelloText.t("modtext.visualrange.left", "left");
        // One notice (kind RANGE): toast by default, per Notifier's settings; chat when asked for here or there.
        String chatLine = "§f" + name + " " + colour + verb + JelloText.t("modtext.visualrange.yourRange", "§7 your render distance");
        if (this.notification.getCurrentValue() && Client.getInstance().notificationManager != null) {
            Client.getInstance().notificationManager.post(Notice.of(NoticeKind.RANGE, name,
                            (entered ? JelloText.t("modtext.visualrange.enteredToast", "Entered render distance") : JelloText.t("modtext.visualrange.leftToast", "Left render distance")))
                    .pill(UxIcons.FRIEND, entered ? UxRender.ACCENT : UxRender.mix(UxRender.WHITE, 0xFF000000, 0.35F), 2200L)
                    .chat(chatLine, this.chat.getCurrentValue()));
        } else if (this.chat.getCurrentValue()) {
            MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + chatLine);
        }
        if (this.sound.getCurrentValue()) {
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_PLING,
                    entered ? 1.6F : 1.0F));
        }
    }
}
