package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.TextureImpl;

/**
 * The Jello tag of this lane, styled after Nametags: soft shadow, the Nametags background, light text, a thin accent
 * strip at the bottom. A title line and an optional smaller caption line.
 */
final class JelloTag {
    private static final TrueTypeFont TITLE = ResourceRegistry.JelloLightFont20;
    private static final TrueTypeFont CAPTION = ResourceRegistry.JelloLightFont14;
    private static final float PAD = 7.0F;
    private static final float STRIP = 2.0F;
    private static int background;

    private JelloTag() {
    }

    /** Height of a tag in tag units. */
    static float height(@Nullable String caption) {
        return TITLE.getHeight() + (caption != null ? CAPTION.getHeight() : 0) + 4.0F + STRIP;
    }

    /** Draws the tag centred on x = 0, top at y = {@code top}, in the current GL units. */
    static void draw(float top, String title, @Nullable String caption, int accent) {
        if (background == 0) {
            background = RenderUtil.applyAlpha(
                    RenderUtil.method17690(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor(), 75.0F), 0.5F);
        }
        int width = Math.max(TITLE.getWidth(title), caption != null ? CAPTION.getWidth(caption) : 0);
        float left = -width / 2.0F - PAD;
        float right = width / 2.0F + PAD;
        float bottom = top + height(caption);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glAlphaFunc(519, 0.0F);
        RenderUtil.drawRoundedRect(left, top, right - left, bottom - top, 10.0F, 0.5F);
        RenderUtil.drawRect(left, top, right, bottom, background);
        RenderUtil.drawRect(left, bottom - STRIP, right, bottom, RenderUtil.applyAlpha(accent, 0.6F));
        TextureImpl.unbind();
        int text = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        RenderUtil.drawString(TITLE, -TITLE.getWidth(title) / 2.0F, top + 2.0F, title, text);
        if (caption != null) {
            RenderUtil.drawString(CAPTION, -CAPTION.getWidth(caption) / 2.0F, top + 1.0F + TITLE.getHeight(), caption,
                    RenderUtil.applyAlpha(text, 0.7F));
        }
    }

    /**
     * Draws the tag as a camera-facing billboard with its bottom at the camera-relative point (x, y, z), in the compat
     * world mode (Nametags' transform). {@code scale} 1 is Nametags' size.
     */
    static void drawBillboard(double x, double y, double z, float scale, String title, @Nullable String caption, int accent) {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glPushMatrix();
        GL11.glTranslated(x, y, z);
        GL11.glRotatef(WorldRender.cameraYaw(), 0.0F, -1.0F, 0.0F);
        GL11.glRotatef(WorldRender.cameraPitch(), 1.0F, 0.0F, 0.0F);
        GL11.glScalef(-0.009F * scale, -0.009F * scale, -0.009F * scale);
        draw(-height(caption), title, caption, accent);
        GL11.glPopMatrix();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }
}
