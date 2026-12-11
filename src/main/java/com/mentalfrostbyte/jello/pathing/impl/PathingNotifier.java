package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import net.minecraft.client.Minecraft;

/**
 * Jello toasts for pathing (C7 {@code NotificationManager.send}). Safe from any thread: Baritone logs from its
 * calculation thread, so the send is moved onto the client thread.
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
        NotificationManager notifications = Client.getInstance().getNotificationManager();
        if (notifications != null) {
            notifications.send(title, message);
        } else {
            Client.logger.info("[{}] {}", title, message);
        }
    }
}
