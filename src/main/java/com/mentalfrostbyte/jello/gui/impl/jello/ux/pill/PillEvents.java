package com.mentalfrostbyte.jello.gui.impl.jello.ux.pill;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopNotify;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;

import java.util.UUID;

/**
 * Totem pops from the shared {@link TotemPops} source (which counts pops whether or not any module is on), gated by
 * the {@code pillTotems} switch in {@code ux.json}. They go through {@code NotificationManager.post} (kind TOTEM), which
 * picks toast, pill or off from Notifier's settings (M6, CR-M6-8); while TotemPopNotify is on it reports pops itself,
 * so this stays quiet and each pop shows once. Module toggles are polled by the pill itself.
 */
public final class PillEvents implements TotemPops.Listener {
    public static final PillEvents INSTANCE = new PillEvents();

    private PillEvents() {
    }

    public static void register() {
        TotemPops.addListener(INSTANCE);
    }

    @Override
    public void onPop(TotemPops.Pop pop) {
        if (!UxRender.jello() || !UxStore.pillTotems()) {
            return;
        }
        if (moduleReports()) {
            return;
        }
        String name = pop.self() ? JelloText.t("pill.you", "You") : pop.name();
        post(Notice.of(NoticeKind.TOTEM, JelloText.t("pill.totem.popped", "{0} popped a totem", name), pop.count() == 1 ? JelloText.t("pill.totem.firstPop", "First pop") : JelloText.t("pill.totem.pops", "{0} pops", pop.count()))
                .pill(UxIcons.SHIELD, pop.self() ? UxRender.RED : UxRender.ORANGE, 2600L)
                .priority(pop.self() ? Notice.Priority.HIGH : Notice.Priority.NORMAL));
    }

    @Override
    public void onDeath(UUID id, String name, int pops, boolean self) {
        if (!UxRender.jello() || !UxStore.pillTotems()) {
            return;
        }
        if (moduleReports()) {
            return;
        }
        post(Notice.of(NoticeKind.TOTEM, JelloText.t("pill.totem.died", "{0} died", self ? JelloText.t("pill.you", "You") : name), pops == 1 ? JelloText.t("pill.totem.afterPop", "after {0} pop", pops) : JelloText.t("pill.totem.afterPops", "after {0} pops", pops))
                .pill(UxIcons.CROSS, UxRender.RED, 2600L)
                .priority(Notice.Priority.HIGH));
    }

    private static boolean moduleReports() {
        TotemPopNotify module = Client.getInstance().getModule(TotemPopNotify.class);
        return module != null && module.isEnabled();
    }

    private static void post(Notice notice) {
        NotificationManager notifications = Client.getInstance().notificationManager;
        if (notifications != null) {
            notifications.post(notice);
        }
    }
}
