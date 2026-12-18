package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.jello.gui.base.elements.impl.image.types.FadedImage;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.newdawn.slick.opengl.Texture;

import java.util.function.Supplier;

/**
 * One card of the mode-select screen (lane b5-splash): the original card (art without its baked label, frosted portal,
 * hover lift and tint) with its name and version range drawn live, so they are sharp at any size and always true. The
 * big No Addons card puts the range under the name; the small ones put it before the name. Its number key shows in a
 * keycap while the screen is used with the keyboard.
 */
final class ModeCard extends FadedImage {
    private static final int WHITE = 0xFFFEFEFE;

    final ClientMode mode;
    private final String title;
    private final String key;
    private final Supplier<String> range;
    private boolean keycap;
    private boolean lastUsed;
    /** The top row (keycaps, the tag) is taken: the name and range sit lower, on every card alike. */
    private boolean topRow;

    ModeCard(CustomGuiScreen parent, String name, int x, int y, int width, int height, Texture art, ClientMode mode,
             String title, int number, Supplier<String> range) {
        super(parent, name, x, y, width, height, art);
        this.mode = mode;
        this.title = title;
        this.key = Integer.toString(number);
        this.range = range;
    }

    void setKeycap(boolean keycap) {
        this.keycap = keycap;
    }

    /**
     * Marks this card as the mode picked last time: a small "Last used" tag in the keycap row. While any card has it,
     * every card leaves that row free, as with keycaps, so the names stay level.
     */
    void setLastUsed(boolean lastUsed, boolean anyCard) {
        this.lastUsed = lastUsed;
        this.topRow = anyCard;
    }

    private boolean big() {
        return this.getHeightA() > 80;
    }

    @Override
    protected void drawOver(float left, float top, float partialTicks) {
        float right = left + this.getWidthA() - (this.big() ? 20.0F : 18.0F);
        String qualifier = this.range.get();
        int dim = GuiUx.alpha(WHITE, 0.55F);
        if (this.big()) {
            float shift = this.keycap || this.topRow ? 2.0F : 0.0F;
            GuiUx.draw(c -> {
                c.text(HudLook.text(), this.title, right, top + 28.0F + shift, 22.0F, WHITE, Ui6Canvas.Align.RIGHT);
                c.text(HudLook.strong(), qualifier, right, top + 54.0F + shift * 2.0F, 14.0F, dim, Ui6Canvas.Align.RIGHT);
            });
        } else {
            float middle = top + this.getHeightA() / 2.0F + (this.keycap || this.topRow ? 8.0F : 0.0F);
            GuiUx.draw(c -> {
                float titleWidth = c.text(HudLook.text(), this.title, right, middle - 11.0F, 22.0F, WHITE, Ui6Canvas.Align.RIGHT);
                c.text(HudLook.strong(), qualifier, right - titleWidth - 11.0F, middle - 7.0F, 14.0F, dim, Ui6Canvas.Align.RIGHT);
            });
        }
        float tagRight = right;
        if (this.keycap) {
            tagRight = left + this.getWidthA() - 10.0F - drawKeycap(left + this.getWidthA() - 10.0F, top + 8.0F, this.key, true) - 6.0F;
        }
        if (this.lastUsed) {
            this.drawTag(tagRight, top + 9.0F);
        }
    }

    /** The "Last used" tag, its right edge at {@code right}: a rounded box in Jello 6, a pill in Jello 5. */
    private void drawTag(float right, float top) {
        String tag = JelloText.t("switch.lastused", "Last used");
        float size = 11.0F;
        float height = 16.0F;
        float width = HudLook.strong().width(tag, size, HudLook.unit()) + 12.0F;
        float radius = GuiUx.six() ? 4.0F : height / 2.0F;
        GuiUx.draw(c -> {
            c.roundRect(right - width, top, width, height, radius, GuiUx.alpha(WHITE, 0.2F));
            c.text(HudLook.strong(), tag, right - width / 2.0F, top + 2.5F, size, GuiUx.alpha(WHITE, 0.92F), Ui6Canvas.Align.CENTER);
        });
    }

    /**
     * A key in a rounded outline, 18 tall, its right edge at {@code right} (or its left edge at {@code right} when
     * {@code fromRight} is false). Returns its width.
     */
    static float drawKeycap(float edge, float top, String key, boolean fromRight) {
        float textWidth = HudLook.strong().width(key, 11.0F, HudLook.unit());
        float width = Math.max(18.0F, textWidth + 10.0F);
        float x = fromRight ? edge - width : edge;
        GuiUx.draw(c -> {
            c.roundRect(x, top, width, 18.0F, 4.0F, 0, 1.0F, GuiUx.alpha(WHITE, 0.55F));
            c.text(HudLook.strong(), key, x + width / 2.0F, top + 3.0F, 11.0F, GuiUx.alpha(WHITE, 0.85F), Ui6Canvas.Align.CENTER);
        });
        return width;
    }
}
