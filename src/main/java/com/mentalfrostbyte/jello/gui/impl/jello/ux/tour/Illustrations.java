package com.mentalfrostbyte.jello.gui.impl.jello.ux.tour;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/** The tour's vector illustrations: miniature Jello UI drawn with the UX shapes and icons, gently animated. */
final class Illustrations {
    private Illustrations() {
    }

    private static float wave(double period, double phase) {
        return (float) Math.sin(SigmaClock.millis() / period * Math.PI * 2 + phase);
    }

    private static void card(float x, float y, float w, float h, float r, float a) {
        UxRender.shadow(x, y, w, h, r, 14, 4, 0.1F * a);
        UxRender.round(x, y, w, h, r, alpha(UxRender.WHITE, a));
    }

    private static void keycap(float x, float y, String label, float a) {
        float w = UxRender.width(UxRender.LIGHT18, label) + 26;
        UxRender.shadow(x, y, w, 34, 8, 10, 3, 0.12F * a);
        UxRender.round(x, y, w, 34, 8, alpha(UxRender.WHITE, a));
        UxRender.roundStroke(x + 0.5F, y + 0.5F, w - 1, 33, 8, 1, alpha(UxRender.TEXT, 0.08F * a));
        UxRender.textCentered(UxRender.LIGHT18, x + w / 2, y + (34 - UxRender.height(UxRender.LIGHT18)) / 2.0F, label, alpha(UxRender.TEXT, 0.75F * a));
    }

    private static float keycapWidth(String label) {
        return UxRender.width(UxRender.LIGHT18, label) + 26;
    }

    /** Four category panels with module rows; one module lights up. */
    static void clickGui(float x, float y, float w, float h, float a) {
        String[] titles = {"Combat", "Movement", "Render", "World"};
        float pw = 104, gap = 16;
        float x0 = x + (w - (4 * pw + 3 * gap)) / 2;
        int lit = (int) ((SigmaClock.millis() / 1200) % 5);
        for (int i = 0; i < 4; i++) {
            float px = x0 + i * (pw + gap), py = y + 30 + (i % 2) * 8;
            card(px, py, pw, 150, 8, a);
            UxRender.text(UxRender.LIGHT18, px + 10, py + 8, titles[i], alpha(UxRender.TEXT, 0.7F * a));
            for (int r = 0; r < 5; r++) {
                float ry = py + 38 + r * 21;
                boolean on = i == 1 && r == lit;
                if (on) {
                    UxRender.rect(px, ry - 3, pw, 21, alpha(UxRender.ACCENT, a));
                }
                UxRender.round(px + 10, ry + 5, 46 + (r * 13 % 30), 6, 3, alpha(on ? UxRender.WHITE : UxRender.TEXT, (on ? 0.95F : 0.12F) * a));
            }
        }
        float kw = keycapWidth("Right Shift");
        keycap(x + w - kw - 26, y + h - 50 + 3 * wave(1600, 0), "Right Shift", a);
    }

    /** A search bar with results and a sliding highlight. */
    static void spotlight(float x, float y, float w, float h, float a) {
        float bw = 340, bx = x + 36, by = y + 22;
        card(bx, by, bw, 170, 12, a);
        UxIcons.SEARCH.draw(bx + 22, by + 22, 16, alpha(UxRender.TEXT, 0.45F * a));
        UxRender.text(UxRender.LIGHT20, bx + 40, by + 10, "kil", alpha(UxRender.TEXT, 0.8F * a));
        UxRender.rect(bx + 40 + UxRender.width(UxRender.LIGHT20, "kil") + 2, by + 13, 1.5F, 20, alpha(UxRender.ACCENT, (0.6F + 0.4F * wave(1000, 0)) * a));
        UxRender.hairline(bx, by + 44, bw, alpha(UxRender.TEXT, 0.07F * a));
        float sel = (wave(2400, 0) + 1) / 2;
        UxRender.round(bx + 8, by + 52 + sel * 38, bw - 16, 34, 8, alpha(UxRender.ACCENT, 0.12F * a));
        String[] rows = {"KillAura", "Kill Effects", "AutoKill"};
        UxIcons[] icons = {UxIcons.MODULE, UxIcons.SETTING, UxIcons.MODULE};
        for (int i = 0; i < rows.length; i++) {
            float ry = by + 52 + i * 38;
            UxRender.round(bx + 18, ry + 7, 20, 20, 6, alpha(UxRender.ACCENT, 0.12F * a));
            icons[i].draw(bx + 28, ry + 17, 12, alpha(UxRender.ACCENT, a));
            UxRender.text(UxRender.LIGHT18, bx + 48, ry + 8, rows[i], alpha(UxRender.TEXT, 0.75F * a));
        }
        float k1 = keycapWidth("Ctrl");
        keycap(x + w - k1 - keycapWidth("Space") - 36, y + h - 50, "Ctrl", a);
        UxRender.textCentered(UxRender.LIGHT18, x + w - keycapWidth("Space") - 29, y + h - 44, "+", alpha(UxRender.TEXT, 0.4F * a));
        keycap(x + w - keycapWidth("Space") - 20, y + h - 50, "Space", a);
    }

    /** A map with a route to a pin and its callout card. */
    static void map(float x, float y, float w, float h, float a) {
        int[] greens = {0xFF9CC98A, 0xFF8FBF7C, 0xFFA7D195, 0xFF97C484};
        float tile = 37;
        for (int i = 0; i * tile < w; i++) {
            for (int j = 0; j * tile < h; j++) {
                UxRender.rect(x + i * tile, y + j * tile, tile, tile, alpha(greens[(i * 7 + j * 3) % 4], 0.55F * a));
            }
        }
        UxRender.round(x + w * 0.62F, y - 10, 70, h + 20, 30, alpha(0xFF7DB8E8, 0.6F * a));
        float px = x + 120, py = y + 150;
        float tx = x + 330, ty = y + 92;
        float t = (float) ((SigmaClock.millis() % 2400) / 2400.0);
        int n = 14;
        for (int i = 0; i < n; i++) {
            float f0 = (i + t) / n, f1 = Math.min(1, f0 + 0.035F);
            UxRender.line(lerp(px, tx, f0), lerp(py, ty, f0) - 30 * (float) Math.sin(f0 * Math.PI),
                    lerp(px, tx, f1), lerp(py, ty, f1) - 30 * (float) Math.sin(f1 * Math.PI), 3, alpha(UxRender.ACCENT, a), true);
        }
        UxRender.circle(px, py, 8, alpha(UxRender.WHITE, a));
        UxRender.circle(px, py, 5, alpha(UxRender.ACCENT, a));
        float bounce = 3 * Math.abs(wave(1400, 0));
        UxRender.shadow(tx - 9, ty - 4, 18, 6, 3, 6, 0, 0.12F * a);
        UxRender.circle(tx, ty - 22 - bounce, 13, alpha(UxRender.ACCENT, a));
        UxRender.convex(new float[]{tx - 9, ty - 15 - bounce, tx + 9, ty - 15 - bounce, tx, ty - bounce}, alpha(UxRender.ACCENT, a));
        UxRender.circle(tx, ty - 22 - bounce, 5, alpha(UxRender.WHITE, a));
        float cx = tx + 22, cy = ty - 4;
        card(cx, cy, 170, 80, 10, a);
        UxRender.text(UxRender.LIGHT18, cx + 12, cy + 8, "Village", alpha(UxRender.TEXT, 0.85F * a));
        UxRender.tabular(UxRender.LIGHT14, cx + 12, cy + 30, "492 m  -  1:08", alpha(UxRender.TEXT, 0.5F * a));
        UxRender.round(cx + 12, cy + 50, 60, 22, 11, alpha(UxRender.ACCENT, a));
        UxRender.textCentered(UxRender.LIGHT14, cx + 42, cy + 53, "Go", alpha(UxRender.WHITE, a));
        UxRender.round(cx + 80, cy + 50, 30, 22, 11, alpha(UxRender.TEXT, 0.06F * a));
        UxIcons.MORE.draw(cx + 95, cy + 61, 14, alpha(UxRender.TEXT, 0.5F * a));
    }

    /** A screen frame with movable HUD boxes, one being dragged. */
    static void hud(float x, float y, float w, float h, float a) {
        float fx = x + 60, fy = y + 18, fw = w - 120, fh = h - 36;
        UxRender.round(fx, fy, fw, fh, 10, alpha(0xFF7FA3C9, 0.45F * a));
        UxRender.round(fx + fw / 2 - 60, fy + 8, 120, 22, 11, alpha(UxRender.DARK, 0.9F * a));
        UxIcons.MUSIC.draw(fx + fw / 2 - 44, fy + 19, 12, alpha(UxRender.WHITE, a));
        for (int i = 0; i < 4; i++) {
            UxRender.round(fx + fw / 2 + 14 + i * 6, fy + 19 - 3 - i % 2 * 2, 3, 6 + i % 2 * 4, 1.5F, alpha(UxRender.ACCENT, a));
        }
        dashed(fx + 14, fy + 40, 90, 70, alpha(UxRender.WHITE, 0.8F * a));
        for (int r = 0; r < 4; r++) {
            UxRender.round(fx + 22, fy + 50 + r * 14, 50 + r * 6, 6, 3, alpha(UxRender.WHITE, 0.8F * a));
        }
        float drag = 14 * wave(2600, 0);
        float bx = fx + fw - 130 + drag, by = fy + fh - 70;
        UxRender.round(bx, by, 110, 54, 8, alpha(UxRender.WHITE, 0.85F * a));
        UxRender.roundStroke(bx, by, 110, 54, 8, 2, alpha(UxRender.ACCENT, a));
        UxRender.text(UxRender.LIGHT14, bx + 10, by + 8, "Coordinates", alpha(UxRender.TEXT, 0.6F * a));
        UxRender.tabular(UxRender.LIGHT14, bx + 10, by + 28, "128  64  -301", alpha(UxRender.TEXT, 0.8F * a));
        float mx = bx + 84, my = by + 38;
        UxRender.convex(new float[]{mx, my, mx, my + 18, mx + 5, my + 14, mx + 12, my + 13}, alpha(UxRender.DARK, a));
    }

    private static void dashed(float x, float y, float w, float h, int color) {
        for (float i = 0; i < w; i += 8) {
            UxRender.rect(x + i, y, Math.min(4, w - i), 1.5F, color);
            UxRender.rect(x + i, y + h - 1.5F, Math.min(4, w - i), 1.5F, color);
        }
        for (float j = 0; j < h; j += 8) {
            UxRender.rect(x, y + j, 1.5F, Math.min(4, h - j), color);
            UxRender.rect(x + w - 1.5F, y + j, 1.5F, Math.min(4, h - j), color);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
