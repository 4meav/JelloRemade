package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * The Jello tag of this lane, styled after NameTags: soft shadow, the NameTags background, light text, a thin accent
 * strip at the bottom. A title line and an optional smaller caption line.
 */
final class JelloTag {
    private static final TrueTypeFont TITLE = ResourceRegistry.JelloLightFont20;
    private static final TrueTypeFont CAPTION = ResourceRegistry.JelloLightFont14;
    private static final float PAD = 7.0F;
    private static final float STRIP = 2.0F;

    private JelloTag() {
    }

    /** Height of a tag in tag units. */
    static float height(@Nullable String caption) {
        return TITLE.getHeight() + (caption != null ? CAPTION.getHeight() : 0) + 4.0F + STRIP;
    }

    /** Draws the tag centred on x = 0, top at y = {@code top}, in the frame's current units. */
    static void draw(float top, String title, @Nullable String caption, int accent) {
        int width = Math.max(GuiUx.width(TITLE, title), caption != null ? GuiUx.width(CAPTION, caption) : 0);
        float left = -width / 2.0F - PAD;
        float right = width / 2.0F + PAD;
        float bottom = top + height(caption);
        WorldLabels.panel(left, top, right - left, bottom - top, WorldLabels.background(), 10.0F);
        WorldLabels.bar(left, bottom - STRIP, right - left, STRIP, 1.0F, RenderUtil.applyAlpha(accent, 0.6F));
        int text = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        GuiUx.text(TITLE, -GuiUx.width(TITLE, title) / 2.0F, top + 2.0F, title, text);
        if (caption != null) {
            GuiUx.text(CAPTION, -GuiUx.width(CAPTION, caption) / 2.0F, top + 1.0F + TITLE.getHeight(), caption,
                    RenderUtil.applyAlpha(text, 0.7F));
        }
    }

    /** Draws the tag as a label with its bottom at the world point (x, y, z). {@code scale} 1 is NameTags' size. */
    static void billboard(WorldLabels labels, double x, double y, double z, float scale, String title,
            @Nullable String caption, int accent) {
        labels.billboard(x, y, z, 0.009F * scale, () -> draw(-height(caption), title, caption, accent));
    }
}
