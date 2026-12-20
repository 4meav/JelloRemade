package com.mentalfrostbyte.jello.module.impl.render.visx;

import com.mentalfrostbyte.jello.i18n.JelloText;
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
 * <p>One listener is registered for every instance and checks the live one's {@link #isEnabled()}, so a config load
 * (which flips the flag without {@code onEnable}) needs nothing extra.
 */
public class TotemPopNotify extends Module implements TotemPops.Listener {
    private final BooleanSetting chat;
    private final BooleanSetting notification;
    private final BooleanSetting self;
    private final BooleanSetting deaths;

    static {
        // One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
        TotemPops.addListener(new TotemPops.Listener() {
            @Override
            public void onPop(TotemPops.Pop pop) {
                TotemPopNotify module = Client.getInstance().getModule(TotemPopNotify.class);
                if (module != null) {
                    module.onPop(pop);
                }
            }

            @Override
            public void onDeath(UUID id, String name, int pops, boolean self) {
                TotemPopNotify module = Client.getInstance().getModule(TotemPopNotify.class);
                if (module != null) {
                    module.onDeath(id, name, pops, self);
                }
            }
        });
    }

    public TotemPopNotify() {
        super(ModuleCategory.MISC, "TotemPopNotify", "Tells you when players pop totems");
        this.registerSetting(this.chat = new BooleanSetting("Chat", "Also write pops in chat", false));
        this.registerSetting(this.notification = new BooleanSetting("Notification", "Report pops (where: Notifier's Totem pops setting)", true));
        this.registerSetting(this.self = new BooleanSetting("Self", "Also report your own pops", true));
        this.registerSetting(this.deaths = new BooleanSetting("Deaths", "Report players dying after popping", true));
    }

    @Override
    public void onPop(TotemPops.Pop pop) {
        if (!this.isEnabled() || (pop.self() && !this.self.getCurrentValue())) {
            return;
        }
        String name = pop.self() ? JelloText.t("modtext.totempopnotify.you", "You") : pop.name();
        String totems = pop.count() == 1 ? JelloText.t("modtext.totempopnotify.totemOne", "{0} totem", pop.count()) : JelloText.t("modtext.totempopnotify.totemMany", "{0} totems", pop.count());
        this.report(pop.name(), JelloText.t("modtext.totempopnotify.popped", "{0} popped {1}", name, totems),
                JelloText.t("modtext.totempopnotify.poppedChat", "§f{0} §7popped §f{1}", name, totems), pop.self());
    }

    @Override
    public void onDeath(UUID id, String name, int pops, boolean self) {
        if (!this.isEnabled() || !this.deaths.getCurrentValue() || (self && !this.self.getCurrentValue())) {
            return;
        }
        String who = self ? JelloText.t("modtext.totempopnotify.you", "You") : name;
        String totems = pops == 1 ? JelloText.t("modtext.totempopnotify.totemOne", "{0} totem", pops) : JelloText.t("modtext.totempopnotify.totemMany", "{0} totems", pops);
        this.report(name, JelloText.t("modtext.totempopnotify.died", "{0} died after popping {1}", who, totems),
                JelloText.t("modtext.totempopnotify.diedChat", "§f{0} §7died after popping §f{1}", who, totems), true);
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
