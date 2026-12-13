package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;

import java.util.UUID;

/**
 * TotemPopNotify (lane VISX): a chat line and a Jello notification when a player pops a totem of undying
 * ("Steve popped 3 totems"), and when a player dies after popping. Counting is done by {@link TotemPops}, which
 * resets a player's count on death; other HUD elements can subscribe there too.
 * <p>The listener is registered for the module's whole life and checks {@link #isEnabled()}, so a config load (which
 * flips the flag without {@code onEnable}) needs nothing extra; instances left over from a client-mode switch
 * stay quiet.
 */
public class TotemPopNotify extends Module implements TotemPops.Listener {
    private final BooleanSetting chat;
    private final BooleanSetting notification;
    private final BooleanSetting self;
    private final BooleanSetting deaths;

    public TotemPopNotify() {
        super(ModuleCategory.COMBAT, "TotemPopNotify", "Tells you when players pop totems");
        this.registerSetting(this.chat = new BooleanSetting("Chat", "Also write pops in chat", false));
        this.registerSetting(this.notification = new BooleanSetting("Notification", "Report pops (where: Notifier's Totem pops setting)", true));
        this.registerSetting(this.self = new BooleanSetting("Self", "Also report your own pops", true));
        this.registerSetting(this.deaths = new BooleanSetting("Deaths", "Report players dying after popping", true));
        TotemPops.addListener(this);
    }

    @Override
    public void onPop(TotemPops.Pop pop) {
        if (!this.active() || (pop.self() && !this.self.getCurrentValue())) {
            return;
        }
        String name = pop.self() ? "You" : pop.name();
        String totems = pop.count() + (pop.count() == 1 ? " totem" : " totems");
        this.report(pop.name(), name + " popped " + totems,
                "§f" + name + " §7popped §f" + totems, pop.self());
    }

    @Override
    public void onDeath(UUID id, String name, int pops, boolean self) {
        if (!this.active() || !this.deaths.getCurrentValue() || (self && !this.self.getCurrentValue())) {
            return;
        }
        String who = self ? "You" : name;
        String totems = pops + (pops == 1 ? " totem" : " totems");
        this.report(name, who + " died after popping " + totems,
                "§f" + who + " §7died after popping §f" + totems, true);
    }

    /** Enabled, and the registered instance (a client-mode switch makes new module instances). */
    private boolean active() {
        return this.isEnabled() && Client.getInstance().getModule(TotemPopNotify.class) == this;
    }

    /**
     * One notice through {@code NotificationManager.post} (kind TOTEM): toast by default, the pill or off per Notifier's
     * settings, chat when this module's Chat switch or the kind's "in chat" is on. The title is the player's name, so
     * a player's next pop updates their toast instead of stacking. Your own pops and deaths get past Do Not Disturb.
     */
    private void report(String title, String plain, String chatLine, boolean important) {
        if (!this.notification.getCurrentValue() && !this.chat.getCurrentValue()) {
            return;
        }
        NotificationManager notifications = Client.getInstance().notificationManager;
        if (notifications == null) {
            return;
        }
        Notice notice = Notice.of(NoticeKind.TOTEM, title, plain)
                .pill(UxIcons.SHIELD, important ? UxRender.RED : UxRender.ORANGE, 2600L)
                .chat(chatLine, this.chat.getCurrentValue())
                .priority(important ? Notice.Priority.HIGH : Notice.Priority.NORMAL);
        if (!this.notification.getCurrentValue()) {
            // Chat only: Notifier's route is skipped.
            if (mc.gui != null) {
                MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + chatLine);
            }
            return;
        }
        notifications.post(notice);
    }
}
