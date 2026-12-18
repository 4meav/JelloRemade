package com.mentalfrostbyte.jello.gui.impl.jello.ux.tour;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * A friendly empty state: an icon in a soft circle, a short title, one or two lines of help and an optional action
 * button, centred in its box. Use it as a Sigma widget ({@code parent.addToList(new EmptyState(...))}) or draw it
 * from any screen with {@link #draw} and hit-test the returned button rectangle.
 * <pre>{@code
 * new EmptyState(panel, "empty", 0, 120, 260, 220, UxIcons.WAYPOINT, "No waypoints yet",
 *         "Save a spot to come back to it in one click.", "Add current position", PaletteIndex::addWaypointHere);
 * }</pre>
 */
public class EmptyState extends CustomGuiScreen {
    private final UxIcons icon;
    private final String title;
    private final String message;
    private final String buttonLabel;
    private final Runnable action;
    private final Spring hover = new Spring(0, Spring.FAST_OMEGA);
    private float[] button;
    private int mouseX = -1;
    private int mouseY = -1;

    public EmptyState(CustomGuiScreen parent, String name, int x, int y, int width, int height, UxIcons icon, String title, String message,
                      String buttonLabel, Runnable action) {
        super(parent, name, x, y, width, height);
        this.icon = icon;
        this.title = title;
        this.message = message;
        this.buttonLabel = buttonLabel;
        this.action = action;
        this.onClick((screen, mouseButton) -> {
            if (mouseButton == 0 && this.action != null && this.inButton(this.mouseX - this.method13271() + this.xA, this.mouseY - this.method13272() + this.yA)) {
                UxRender.sound("click");
                this.action.run();
            }
        });
    }

    private boolean inButton(float x, float y) {
        float[] b = this.button;
        return b != null && x >= b[0] && x <= b[0] + b[2] && y >= b[1] && y <= b[1] + b[3];
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public void draw(float partialTicks) {
        boolean over = this.inButton(this.mouseX - this.method13271() + this.xA, this.mouseY - this.method13272() + this.yA);
        this.button = draw(this.xA, this.yA, this.widthA, this.heightA, this.icon, this.title, this.message, this.buttonLabel,
                this.hover.target(over ? 1 : 0).get(), 1.0F);
        super.draw(partialTicks);
    }

    /**
     * Draws an empty state centred in the box.
     *
     * @param hover 0..1, the button's hover state
     * @return the button's x, y, width, height, or null without a button
     */
    public static float[] draw(float x, float y, float w, float h, UxIcons icon, String title, String message, String buttonLabel, float hover, float a) {
        List<String> lines = wrap(message, (int) Math.min(w - 40, 320));
        float lineH = UxRender.height(UxRender.LIGHT14) + 2;
        float total = 64 + 16 + UxRender.height(UxRender.LIGHT20) + 6 + lines.size() * lineH + (buttonLabel != null ? 18 + 34 : 0);
        float cx = x + w / 2.0F;
        float top = y + Math.max(8, (h - total) / 2.0F);
        UxRender.circle(cx, top + 32, 32, alpha(UxRender.ACCENT, 0.09F * a));
        icon.draw(cx, top + 32, 28, alpha(UxRender.ACCENT, 0.9F * a));
        float ty = top + 64 + 16;
        UxRender.textCentered(UxRender.LIGHT20, cx, ty, title, alpha(UxRender.TEXT, 0.8F * a));
        ty += UxRender.height(UxRender.LIGHT20) + 6;
        for (String line : lines) {
            UxRender.textCentered(UxRender.LIGHT14, cx, ty, line, alpha(UxRender.TEXT, 0.5F * a));
            ty += lineH;
        }
        if (buttonLabel == null) {
            return null;
        }
        float bw = UxRender.width(UxRender.LIGHT14, buttonLabel) + 44;
        float bh = 34;
        float bx = cx - bw / 2.0F, by = ty + 18;
        UxRender.shadow(bx, by, bw, bh, bh / 2, 10, 3, (0.12F + 0.08F * hover) * a);
        UxRender.round(bx, by, bw, bh, bh / 2, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.08F * hover), a));
        UxIcons.PLUS.draw(bx + 18, by + bh / 2, 13, alpha(UxRender.WHITE, a));
        UxRender.text(UxRender.LIGHT14, bx + 30, by + (bh - UxRender.height(UxRender.LIGHT14)) / 2.0F, buttonLabel, alpha(UxRender.WHITE, a));
        return new float[]{bx, by, bw, bh};
    }

    /** Greedy word wrap. */
    public static List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return lines;
        }
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (UxRender.width(UxRender.LIGHT14, next) > maxWidth && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
