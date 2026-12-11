package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jello notifications for the protect modules, safe to call from the Netty thread. Each key shows at most once every
 * {@link #COOLDOWN_MS}: a flood of blocked packets makes one toast, not hundreds.
 */
final class ProtectNotify {
    private static final long COOLDOWN_MS = 3000L;
    private static final Map<String, Long> LAST_SHOWN = new ConcurrentHashMap<>();

    private ProtectNotify() {
    }

    static void send(String key, String title, String message) {
        long now = System.currentTimeMillis();
        Long last = LAST_SHOWN.get(key);
        if (last != null && now - last < COOLDOWN_MS) {
            return;
        }
        LAST_SHOWN.put(key, now);
        Minecraft.getInstance().execute(() -> {
            if (Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send(new Notification(title, message));
            }
        });
    }
}
