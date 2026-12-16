package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

import java.util.List;

/**
 * A column of text lines drawn like Jello ActiveMods: light 20 text in white, with the same shadow as the module list
 * in the active style behind each line. Lines align to the side of the screen the element is anchored to. Hidden until the user
 * shows it in the HUD editor ({@link #defaultShown()}), so the default HUD stays the 1.16 one.
 */
abstract class TextListElement implements SigmaHudElement {
    private static final int DETAIL_GAP = 6;
    private static final int LINE_GAP = 1;
    private static final int TEXT_COLOR = HudLook.alpha(0xFFFFFF, 0.95F);
    private static final int DETAIL_COLOR = HudLook.alpha(0xFFFFFF, 0.6F);

    /** One line: {@code text}, then {@code detail} (may be null) in a dimmer white. */
    protected record Line(String text, String detail) {
    }

    /** The live lines; empty draws nothing. */
    protected abstract List<Line> lines();

    /** Sample lines for the HUD editor, and the size while there are no live lines (so the box can be grabbed). */
    protected abstract List<Line> previewLines();

    @Override
    public boolean defaultShown() {
        return false;
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        List<Line> lines = this.lines();
        return measure(lines.isEmpty() ? this.previewLines() : lines);
    }

    @Override
    public void render(float partialTicks) {
        this.draw(this.lines());
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.draw(this.previewLines());
    }

    /** Width of {@code text} in the list font. */
    protected static int textWidth(String text) {
        return HudUx.width(HudUx.LIGHT20, text);
    }

    private static int width(Line line) {
        int width = textWidth(line.text());
        return line.detail() == null ? width : width + DETAIL_GAP + textWidth(line.detail());
    }

    private static int lineHeight() {
        return HudUx.height(HudUx.LIGHT20) + LINE_GAP;
    }

    private static Size measure(List<Line> lines) {
        int width = 1;
        for (Line line : lines) {
            width = Math.max(width, width(line));
        }
        return new Size(width, Math.max(1, lines.size() * lineHeight()));
    }

    private void draw(List<Line> lines) {
        if (lines.isEmpty()) {
            return;
        }

        int column = HudLayout.column(HudLayoutStore.get(this).anchor());
        int boxWidth = measure(lines).width();
        HudUx.frame(() -> {
            int y = 0;
            for (Line line : lines) {
                int lineWidth = width(line);
                int x = column == 2 ? boxWidth - lineWidth : column == 1 ? (boxWidth - lineWidth) / 2 : 0;
                shadow(line, column, x, y, lineWidth);
                HudUx.text(HudUx.LIGHT20, x, y, line.text(), TEXT_COLOR);
                if (line.detail() != null) {
                    HudUx.text(HudUx.LIGHT20, x + textWidth(line.text()) + DETAIL_GAP, y, line.detail(), DETAIL_COLOR);
                }
                y += lineHeight();
            }
        });
    }

    /** ActiveMods' shadow behind a line: the soft image in Jello 5, a glow around the letters in Jello 6. */
    private static void shadow(Line line, int column, int x, int y, int lineWidth) {
        float image = HudLook.number("activemods.shadow", 0.36F, 0.0F);
        if (image > 0.0F) {
            // three line widths wide, pulled toward the screen edge the list is on
            float glowX = column == 2 ? x - lineWidth * 0.5F - 20.0F : column == 1 ? x - lineWidth : x - lineWidth * 1.5F + 20.0F;
            float strength = (float) Math.sqrt(Math.min(1.2F, lineWidth / 63.0F));
            HudUx.darkGlow(glowX, y - 20, lineWidth * 3.0F, lineHeight() + 40, HudLook.alpha(0xFEFEFE, image * strength));
        }

        int glow = HudLook.color("activemods.textShadow", 0x00000000, 0x73000000);
        if (glow >>> 24 != 0) {
            String text = line.detail() == null ? line.text() : line.text() + " " + line.detail();
            HudUx.canvas().textGlow(HudLook.text(), text, x, y + 1.0F, HudUx.LIGHT20.size(), glow, 3.0F, Ui6Canvas.Align.LEFT);
        }
    }
}
