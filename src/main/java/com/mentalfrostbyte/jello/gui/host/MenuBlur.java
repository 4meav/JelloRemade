package com.mentalfrostbyte.jello.gui.host;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * "Menu Blur" (Jello options): Sigma's GUI blur behind the pause menu and the in-game container and inventory
 * screens, in place of 26.3's own menu blur ({@code mixin.gui.ScreenMixin} drops that one). Not in 1.16.
 *
 * <ul>
 *   <li>The blur fades in when one of those screens opens and out after it closes to the world, on a
 *       {@link Spring#SNAPPY} spring (SigmaClock, so capture frames are stable).</li>
 *   <li>Another vanilla screen in its place (Options from the pause menu) has its own blur: this one stops at once.</li>
 *   <li>A Sigma screen governs the blur as it is ({@link #release}); a blur reset by anyone else (the server closing
 *       a container) ends this one; no world ends it at once.</li>
 *   <li>{@link SigmaScreenHost#guardBlur} leaves a blur this class holds alone; it clears everything else.</li>
 * </ul>
 */
public final class MenuBlur {
    private static final Spring LEVEL = new Spring(Spring.SNAPPY, 0.0F);
    /** The blur flag is on because of this class. */
    private static boolean owns;

    private MenuBlur() {
    }

    /** Whether the menu blur goes behind this screen: Jello, Menu Blur and GUI Blur on, a player in a world. */
    public static boolean covers(@Nullable Screen screen) {
        if (!(screen instanceof PauseScreen pause && pause.showsPauseMenu() || screen instanceof AbstractContainerScreen<?>)) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        return GuiManager.getClientMode() == ClientMode.JELLO
                && GuiManager.get().getMenuBlur()
                && RenderUtil2.guiBlurSetting.getAsBoolean()
                && mc.level != null
                && mc.getCameraEntity() instanceof Player;
    }

    /** Whether the blur showing is this class's (shown or fading out), so the guard leaves it. */
    public static boolean holds() {
        if (owns && Minecraft.getInstance().level == null) {
            drop(true);
        }

        return owns && RenderUtil2.blurActive;
    }

    /** A Sigma screen is showing: it governs the blur from here, as it is. With no world, the blur goes. */
    static void release() {
        if (owns) {
            drop(Minecraft.getInstance().level == null);
        }
    }

    /** Every frame the world renders, before the blur pass (lane B's world-pass hook). */
    public static void update() {
        if (SigmaScreenHost.current() != null) {
            release();
            return;
        }

        if (owns && !RenderUtil2.blurActive) {
            drop(false);
        }

        Screen screen = Minecraft.getInstance().gui.screen();
        boolean on = covers(screen);
        if (!owns) {
            if (!on) {
                return;
            }

            // Take over from any blur already showing (a Sigma screen's), so the radius doesn't jump.
            LEVEL.snapTo(RenderUtil2.blurActive ? Math.min(1.0F, RenderUtil2.blurRadius / 20.0F) : 0.0F);
            owns = true;
        }

        if (!on && screen != null) {
            drop(true);
            return;
        }

        LEVEL.setTarget(on ? 1.0F : 0.0F, Spring.SNAPPY);
        int radius = Math.round(LEVEL.get01() * 20.0F);
        if (!on && radius <= 0) {
            drop(true);
            return;
        }

        RenderUtil2.blurActive = true;
        RenderUtil2.blurRadius = radius;
    }

    private static void drop(boolean clearBlur) {
        owns = false;
        LEVEL.snapTo(0.0F);
        if (clearBlur) {
            RenderUtil2.resetShaders();
        }
    }
}
