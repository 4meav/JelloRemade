package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

/**
 * What the Jello HUD elements of {@code docs/HUD_ELEMENTS.md} share: the palette (white, with orange and red for danger
 * only), the Jello glow behind HUD text, the fade-in/fade-out presence, and the one scale factor.
 */
public final class JelloHud {
    public static final int WHITE = 0xFFFFFFFF;
    /** Hostile, or soon (under 30 % durability). */
    public static final int ORANGE = UxRender.ORANGE;
    /** Urgent: a fusing creeper, a projectile on its way, low health, under 15 % durability. */
    public static final int RED = UxRender.RED;

    private JelloHud() {
    }

    /**
     * The elements' scale, multiplied into every size and drawing. F2's Jello UI scale plugs in here; it is 1 until
     * that lands.
     */
    public static float scale() {
        return 1.0F;
    }

    public static boolean editorOpen() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null && host.getRoot() instanceof HudEditorScreen;
    }

    /**
     * The Jello dark glow behind HUD content (ActiveMods and the Compass draw the same image), around the box (x, y, w,
     * h): three widths wide and 20 units over and under it.
     */
    public static void glow(float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.0F || w <= 0.0F) {
            return;
        }
        float strength = 0.36F * (float) Math.sqrt(Math.min(1.2F, w / 63.0F));
        RenderUtil.drawImage(x - w, y - 20.0F, w * 3.0F, h + 40.0F, Resources.shadowPNG,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), strength * alpha));
    }

    /** A smooth 0..1 sine at {@code hz}, for pulses (never a hard blink). */
    public static float pulse(float hz) {
        double t = SigmaClock.millis() / 1000.0;
        return (float) (0.5 + 0.5 * Math.sin(t * Math.PI * 2.0 * hz));
    }

    /**
     * An element's visibility: fades in on a spring while there is something to show and fades out {@code lingerMs}
     * after it stops.
     */
    public static final class Presence {
        private final Spring alpha = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final long lingerMs;
        private long lastRelevant;
        private boolean ever;

        public Presence(long lingerMs) {
            this.lingerMs = lingerMs;
        }

        /** Feeds this frame's state and returns the alpha to draw with, 0..1. */
        public float update(boolean relevant) {
            long now = SigmaClock.millis();
            if (relevant) {
                this.lastRelevant = now;
                this.ever = true;
            }
            boolean show = relevant || (this.ever && now - this.lastRelevant < this.lingerMs);
            this.alpha.target(show ? 1.0F : 0.0F);
            return Math.max(0.0F, Math.min(1.0F, this.alpha.get()));
        }
    }
}
