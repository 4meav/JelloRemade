package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.util.game.render.BlurEngine;

/**
 * {@link BlurEngine#endBlur()} for HUD elements. 1.16's endBlur reloads the HUD's projection and an identity
 * modelview after drawing the blur, which was the HUD's own state in 1.16; here an element draws under its HUD-editor
 * placement, so the reset would move whatever it draws next back to the unmoved place. This keeps the caller's
 * matrices.
 */
public final class HudBlur {
    private HudBlur() {
    }

    public static void endBlur() {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            BlurEngine.endBlur();
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
        }
    }
}
