package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/** Colours, glass styles and small drawing helpers of the Atlas HUD boards (board px are UI 6 logical units). */
final class HudStyle {
    static final int WHITE = 0xFFFFFFFF;
    static final int BLUE = 0xFF3D99F6;
    static final int PARTY = 0xFF1FA463;
    static final int INK = 0xFF1D1D1F;
    static final int INK_2 = 0xFF4C4D55;
    /** The boards' {@code .dark}: rgba(18,24,38,.55), blurred, with a faint white edge. */
    static final GlassStyle DARK = new GlassStyle(0xFF121826, 0.55F, 1.2F, 1.0F, 0.14F, null);
    /** The boards' {@code .dglass} pills over the world. */
    static final GlassStyle PILL = new GlassStyle(0xFF0E141E, 0.62F, 1.2F, 1.0F, 0.16F,
            new ShadowStyle(0.0F, 10.0F, 34.0F, 0.0F, 0x59000000));

    private HudStyle() {
    }

    static int white(float alpha) {
        return Ui6Color.withAlpha(WHITE, alpha);
    }

    static Ui6Font light() {
        return Ui6Font.get("body");
    }

    static Ui6Font medium() {
        return Ui6Font.get("bodyMedium");
    }

    /** Text with its line box's top at {@code y}, centred on {@code cx}, with the boards' soft text shadow. */
    static void shadowText(Ui6Canvas canvas, Ui6Font font, String text, float cx, float y, float size, int color) {
        canvas.text(font, text, cx, y + 1.0F, size, Ui6Color.mulAlpha(0x99000000, Ui6Color.alpha(color) / 255.0F),
                Ui6Canvas.Align.CENTER);
        canvas.text(font, text, cx, y, size, color, Ui6Canvas.Align.CENTER);
    }

    /** A round soft shadow under a marker: CSS {@code 0 dy blur rgba(0,0,0,a)} of a disc. */
    static void discShadow(HudPainter painter, float cx, float cy, float radius, float dy, float blur, float alpha) {
        int core = Ui6Color.withAlpha(0xFF000000, alpha);
        painter.ring(cx, cy + dy, 0.0F, Math.max(0.0F, radius - blur * 0.5F), core, core, false);
        painter.ring(cx, cy + dy, Math.max(0.0F, radius - blur * 0.5F), radius + blur * 0.5F, core,
                Ui6Color.withAlpha(0xFF000000, 0.0F), false);
    }

    /** A value that eases toward its target, frame-rate independently. */
    static final class Smooth {
        private final float speed;
        private float value;
        private boolean started;
        private long at;

        Smooth(float speed) {
            this.speed = speed;
        }

        float to(float target) {
            long now = System.nanoTime();
            if (!this.started) {
                this.started = true;
                this.value = target;
            } else {
                float dt = Math.min(0.25F, (now - this.at) / 1.0E9F);
                this.value += (target - this.value) * (1.0F - (float) Math.exp(-this.speed * dt));
            }
            this.at = now;
            return this.value;
        }
    }
}
