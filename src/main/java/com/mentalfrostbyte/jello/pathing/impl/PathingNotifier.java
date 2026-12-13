package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import net.minecraft.client.Minecraft;

/**
 * Pathing notices through M6's {@code NotificationManager.post} (kind PATHING, or BARITONE for Baritone's own messages),
 * which routes them to the status pill, a toast or nowhere per Notifier's settings (CR-M6-8). The pill shows a goto's
 * arrival and failure itself, so those add nothing on the pill route. A click on the toast opens the Baritone Hub.
 * Safe from any thread: Baritone logs from its calculation thread, so the send is moved onto the client thread.
 */
public final class PathingNotifier {
    private PathingNotifier() {
    }

    public static void send(String title, String message) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> send(title, message));
            return;
        }
        Client.logger.info("[{}] {}", title, message);
        NotificationManager notifications = Client.getInstance().getNotificationManager();
        if (notifications != null) {
            boolean baritone = title.startsWith("Baritone");
            boolean result = title.equals("Arrived") || title.equals("Goto failed");
            boolean bad = result && !title.equals("Arrived") || title.endsWith("error") || title.equals("You died");
            notifications.post(Notice.of(baritone ? NoticeKind.BARITONE : NoticeKind.PATHING, title, message)
                    .pillShowsItself(result)
                    .pill(bad ? UxIcons.ALERT : title.equals("Arrived") ? UxIcons.CHECK : UxIcons.GO,
                            bad ? UxRender.RED : title.equals("Arrived") ? UxRender.GREEN : UxRender.ACCENT, 3200L)
                    .priority(title.equals("You died") ? Notice.Priority.HIGH : Notice.Priority.NORMAL)
                    .onClick(() -> Client.getInstance().guiManager.handleScreen(new BaritoneHubScreen())));
        }
    }
}
