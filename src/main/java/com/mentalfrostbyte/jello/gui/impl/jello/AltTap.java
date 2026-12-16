package com.mentalfrostbyte.jello.gui.impl.jello;

import com.mentalfrostbyte.Client;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/**
 * Tells a tap of a bare Alt from a hold, for a Spotlight bound to it: Alt pressed and released within {@link #TAP_MS} in
 * game, with no other key, mouse button or wheel in between, and the window focused. Holding Alt is left to whatever
 * else reads it (InventoryPreview's memory key), and no event is consumed. Fed by the keyboard and mouse input mixins.
 */
public final class AltTap {
    private static final long TAP_MS = 300L;
    private static final int RELEASE = 0;
    private static final int PRESS = 1;

    private static @Nullable String armed;
    private static long pressedAt;

    private AltTap() {
    }

    public static void onKey(String keyName, int action, KeyEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (keyName.equals(armed)) {
            if (action == RELEASE) {
                armed = null;
                if (System.currentTimeMillis() - pressedAt <= TAP_MS && mc.gui.screen() == null && mc.isWindowActive()) {
                    // After this input pass: Alt+Tab releases the held keys first and takes the focus away just after.
                    mc.schedule(() -> open(keyName));
                }
            }

            return;
        }

        if (action == RELEASE) {
            return;
        }

        armed = null;
        if (action == PRESS && KeyManager.isBareAlt(keyName) && !event.hasControlDown() && !event.hasShiftDown()
                && mc.gui.screen() == null && bound(keyName)) {
            armed = keyName;
            pressedAt = System.currentTimeMillis();
        }
    }

    /** A mouse button or the wheel: whatever Alt is doing now, it is not a tap. */
    public static void cancel() {
        armed = null;
    }

    private static boolean bound(String keyName) {
        Client client = Client.getInstance();
        return client.moduleManager != null && client.moduleManager.getKeyManager().opensSpotlight(keyName);
    }

    private static void open(String keyName) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isWindowActive() && mc.gui.screen() == null) {
            KeyManager.dispatchTap(keyName);
        }
    }
}
