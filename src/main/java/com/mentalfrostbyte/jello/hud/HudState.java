package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;

/**
 * The 1.16 HUD flags the Sigma HUD modules read, on 26.3 names. M6-internal (not part of C8).
 * <ul>
 *   <li>{@code gameSettings.hideGUI} → {@code gui.hud.isHidden()}</li>
 *   <li>{@code gameSettings.showDebugInfo} → {@code debugEntries.isOverlayVisible()}</li>
 *   <li>{@code getMainWindow().getWidth()/getHeight()} → window size in Sigma units. 1.16 returned the framebuffer
 *       size, which equals the window size at {@code scaleFactor} 1 (Windows); on HiDPI the old code was off by the
 *       scale factor, and the port uses Sigma units, which is what the layout math meant.</li>
 * </ul>
 */
public final class HudState {
    private HudState() {
    }

    public static boolean isHudHidden() {
        return Minecraft.getInstance().gui.hud.isHidden();
    }

    public static boolean isDebugOpen() {
        return Minecraft.getInstance().debugEntries.isOverlayVisible();
    }

    /** True while the player list (Tab) shows, as vanilla decides it. What sits at the top of the screen hides then. */
    public static boolean isPlayerListShown() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyPlayerList.isDown() || mc.level == null || mc.player == null) {
            return false;
        }
        return !mc.isLocalServer() || mc.player.connection.getListedOnlinePlayers().size() > 1
                || mc.level.getScoreboard().getDisplayObjective(DisplaySlot.LIST) != null;
    }

    public static int width() {
        return SigmaFrame.getWindowWidth();
    }

    public static int height() {
        return SigmaFrame.getWindowHeight();
    }

    /** 1.16 {@code mainWindow.getGuiScaleFactor()}. */
    public static double guiScale() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }
}
