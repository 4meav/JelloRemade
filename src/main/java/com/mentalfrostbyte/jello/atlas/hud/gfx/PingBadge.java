package com.mentalfrostbyte.jello.atlas.hud.gfx;

import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

/**
 * A ping's badge (board 11): its kind is the shape and the glyph, its sender the fill colour; a white rim and a soft
 * shadow keep it readable on any ground. Drawn the same in the world, on the compass, on MiniMap 2, on the Atlas map, in
 * the feed and on toasts.
 */
public final class PingBadge {
    private static final int RIM = 0xFFFFFFFF;
    private static final int SHADOW = 0x40000000;

    private PingBadge() {
    }

    /** The badge centred on (cx, cy), {@code size} units across, at {@code alpha}. */
    public static void draw(Ui6Canvas c, float cx, float cy, float size, PingKind kind, int color, float alpha) {
        draw(c, c.unit(), cx, cy, size, kind, color, alpha);
    }

    /** As {@link #draw(Ui6Canvas, float, float, float, PingKind, int, float)}; {@code pixels}: physical px per unit. */
    public static void draw(Ui6Canvas c, float pixels, float cx, float cy, float size, PingKind kind, int color, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float r = size / 2.0F;
        float rim = Math.max(1.0F, size * 0.075F);
        c.push();
        c.opacity(alpha);
        switch (kind.shape()) {
            case CIRCLE -> {
                c.circle(cx, cy + size * 0.06F, r + rim * 0.6F, SHADOW);
                c.circle(cx, cy, r, RIM);
                c.circle(cx, cy, r - rim, color);
            }
            case TRIANGLE -> {
                float top = cy - r * 1.02F;
                float base = cy + r * 0.78F;
                float half = r * 1.1F;
                c.triangle(cx, top + size * 0.06F, cx - half, base + size * 0.06F, cx + half, base + size * 0.06F, rim, SHADOW);
                c.triangle(cx, top, cx - half, base, cx + half, base, rim * 0.6F, RIM);
                float in = rim * 1.7F;
                c.triangle(cx, top + in * 1.3F, cx - half + in * 1.15F, base - in * 0.55F, cx + half - in * 1.15F,
                        base - in * 0.55F, rim * 0.3F, color);
            }
            case DIAMOND -> {
                float d = r * 1.08F;
                diamond(c, cx, cy + size * 0.06F, d + rim * 0.4F, SHADOW);
                diamond(c, cx, cy, d, RIM);
                diamond(c, cx, cy, d - rim * 1.4F, color);
            }
        }
        float glyph = size * (kind.shape() == PingKind.Shape.CIRCLE ? 0.56F : 0.5F);
        float gy = kind.shape() == PingKind.Shape.TRIANGLE ? cy + r * 0.08F : cy;
        AtlasIcons.draw(c, pixels, kind.glyph(), cx, gy, glyph, PingColors.glyphOn(color));
        c.pop();
    }

    private static void diamond(Ui6Canvas c, float cx, float cy, float d, int color) {
        c.triangle(cx, cy - d, cx - d, cy, cx + d, cy, 0.0F, color);
        c.triangle(cx - d, cy, cx + d, cy, cx, cy + d, 0.0F, color);
    }
}
