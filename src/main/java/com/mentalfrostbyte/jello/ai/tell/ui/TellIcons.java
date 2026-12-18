package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

/** Tell Jello's icons: Jello AI's line icons, plus the spark of the box and the speech bubble of "didn't understand". */
final class TellIcons {
    private TellIcons() {
    }

    /** {@code icon}, {@code size} square with its top left at (x, y). */
    static void draw(Ui6Canvas c, TellLines.Icon icon, float x, float y, float size, int color) {
        switch (icon) {
            case SPARK -> spark(c, x + size * 0.5F, y + size * 0.5F, size * 0.46F, color);
            case CHAT -> chat(c, x, y, size, color);
            case LOCK -> AiIcon.LOCK.draw(c, x, y, size, color);
            case X -> AiIcon.X.draw(c, x, y, size, color);
            case CLOCK -> AiIcon.CLOCK.draw(c, x, y, size, color);
            case WARN -> AiIcon.WARN.draw(c, x, y, size, color);
            case BOX -> AiIcon.BOX.draw(c, x, y, size, color);
        }
    }

    /** The four-pointed spark, centred on (cx, cy), {@code radius} to each point. */
    static void spark(Ui6Canvas c, float cx, float cy, float radius, int color) {
        float k = radius * 0.24F;
        float[] xs = {0.0F, k, radius, k, 0.0F, -k, -radius, -k};
        float[] ys = {-radius, -k, 0.0F, k, radius, k, 0.0F, -k};
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            c.triangle(cx, cy, cx + xs[i], cy + ys[i], cx + xs[j], cy + ys[j], 0.0F, color);
        }
    }

    /** A speech bubble on the 24-unit grid of Jello AI's icons. */
    private static void chat(Ui6Canvas c, float x, float y, float size, int color) {
        float u = size / 24.0F;
        float w = 2.0F * u;
        float[] outline = {
                x + 4 * u, y + 5 * u, x + 20 * u, y + 5 * u, x + 20 * u, y + 16 * u, x + 10 * u, y + 16 * u,
                x + 6 * u, y + 20 * u, x + 6 * u, y + 16 * u, x + 4 * u, y + 16 * u, x + 4 * u, y + 5 * u};
        c.polyline(outline, w, 0.0F, 0.0F, color);
    }

    /** The colour a line's icon (or its title, when {@code icon} is false) takes for {@code tone}. */
    static int ink(TellLines.Tone tone, boolean icon) {
        return switch (tone) {
            case OK -> AiLook.successInk();
            case WARN -> AiLook.warnInk();
            case DANGER -> AiLook.danger();
            case NEUTRAL -> icon ? AiLook.muted() : AiLook.ink();
        };
    }
}
