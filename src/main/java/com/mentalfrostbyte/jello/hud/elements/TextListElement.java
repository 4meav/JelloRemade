package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;

/**
 * A column of text lines drawn like Jello ActiveMods: {@code JelloLightFont20} in white, with the same soft shadow
 * glow behind each line. Lines align to the side of the screen the element is anchored to. Hidden until the user
 * shows it in the HUD editor ({@link #defaultShown()}), so the default HUD stays the 1.16 one.
 */
abstract class TextListElement implements SigmaHudElement {
    private static final int DETAIL_GAP = 6;
    private static final int LINE_GAP = 1;
    private static final int TEXT_COLOR = RenderUtil2.applyAlpha(-1, 0.95F);
    private static final int DETAIL_COLOR = RenderUtil2.applyAlpha(-1, 0.6F);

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

    private static TrueTypeFont font() {
        return ResourceRegistry.JelloLightFont20;
    }

    /** Width of {@code text} in the list font. */
    protected static int textWidth(String text) {
        return font().getWidth(text);
    }

    private static int width(Line line) {
        int width = font().getWidth(line.text());
        return line.detail() == null ? width : width + DETAIL_GAP + font().getWidth(line.detail());
    }

    private static int lineHeight() {
        return font().getHeight() + LINE_GAP;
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
        TrueTypeFont font = font();
        int y = 0;
        for (Line line : lines) {
            int lineWidth = width(line);
            int x = column == 2 ? boxWidth - lineWidth : column == 1 ? (boxWidth - lineWidth) / 2 : 0;
            // ActiveMods' glow: three line widths wide, pulled toward the screen edge the list is on.
            float glowX = column == 2 ? x - lineWidth * 0.5F - 20.0F : column == 1 ? x - lineWidth : x - lineWidth * 1.5F + 20.0F;
            float glowAlpha = 0.36F * (float) Math.sqrt(Math.min(1.2F, lineWidth / 63.0F));
            RenderUtil.drawImage(glowX, (float) (y - 20), lineWidth * 3.0F, (float) (font.getHeight() + LINE_GAP + 40),
                    Resources.shadowPNG, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), glowAlpha));
            RenderUtil.drawString(font, (float) x, (float) y, line.text(), TEXT_COLOR);
            if (line.detail() != null) {
                RenderUtil.drawString(font, (float) (x + font.getWidth(line.text()) + DETAIL_GAP), (float) y, line.detail(), DETAIL_COLOR);
            }
            y += lineHeight();
        }
    }
}
