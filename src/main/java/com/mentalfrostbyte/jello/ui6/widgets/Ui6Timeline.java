package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mojang.blaze3d.platform.cursor.CursorTypes;

import java.util.function.DoubleFunction;

/** Time controls: a scrubber with keyframe marks, a ruler, and the pieces a track editor draws itself. */
public final class Ui6Timeline {
    private static final double[] STEPS = {0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600};

    private Ui6Timeline() {
    }

    /**
     * A 24-high scrubber: drag or click to move, arrow keys step 1% while focused. A press within 5 units of a key snaps to
     * it.
     *
     * @param keys times of the marks drawn as diamonds
     * @return the new position, in the same time as {@code position}
     */
    public static double scrubber(Ui6Context ui, Object id, double position, double duration, float x, float y, float w,
                                  double... keys) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, 24.0F, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        double span = Math.max(1.0E-6, duration);
        float knob = Ui6Tokens.size("sliderKnob");
        float track = Ui6Tokens.size("sliderTrack");
        float inner = Math.max(1.0F, w - knob);
        double value = position;
        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(id);
            float px = ui.input.pointerX();
            value = (px - x - knob * 0.5F) / inner * span;
            for (double key : keys) {
                if (Math.abs(x + knob * 0.5F + inner * (float) (key / span) - px) <= 5.0F) {
                    value = key;
                }
            }
        }

        for (var key : ui.input.keys(id)) {
            value += key.isRight() ? span / 100.0 : key.isLeft() ? -span / 100.0 : 0.0;
        }

        value = Math.max(0.0, Math.min(span, value));
        Ui6Canvas c = ui.canvas();
        float cy = y + 12.0F;
        float head = x + knob * 0.5F + inner * (float) (value / span);
        c.roundRect(x, cy - track * 0.5F, w, track, track * 0.5F, ui.palette().track());
        c.roundRect(x, cy - track * 0.5F, head - x, track, track * 0.5F, Ui6Theme.accent());
        for (double key : keys) {
            float kx = x + knob * 0.5F + inner * (float) (key / span);
            diamond(c, kx, cy, 5.0F, ui.palette().surface());
            diamond(c, kx, cy, 3.5F, Ui6Theme.accent());
        }

        float grow = ui.hover(id, state.hovered() || state.held());
        float r = knob * 0.5F + grow;
        c.shadow(head - r, cy - r, r * 2.0F, r * 2.0F, r, Ui6Tokens.shadow("knob"));
        c.circle(head, cy, r, Ui6Tokens.color("knob"));
        c.ring(head, cy, r, Ui6Tokens.size("sliderRing"), Ui6Theme.accent());
        ui.focusRing(state, x, y, w, 24.0F, 12.0F);
        return value;
    }

    /** A keyframe mark. */
    public static void diamond(Ui6Canvas c, float cx, float cy, float r, int color) {
        c.triangle(cx - r, cy, cx, cy - r, cx + r, cy, 0.0F, color);
        c.triangle(cx - r, cy, cx, cy + r, cx + r, cy, 0.0F, color);
    }

    /**
     * A time ruler, 18 high, showing {@code from} to {@code to} across {@code w}: labelled ticks at least 70 units apart and
     * four small ones between them.
     */
    public static void ruler(Ui6Context ui, float x, float y, float w, double from, double to, DoubleFunction<String> label) {
        if (!(to > from) || !(w > 0.0F)) {
            return;
        }

        double perUnit = (to - from) / w;
        double step = STEPS[STEPS.length - 1];
        for (double candidate : STEPS) {
            if (candidate / perUnit >= 70.0) {
                step = candidate;
                break;
            }
        }

        Ui6Canvas c = ui.canvas();
        double minor = step / 5.0;
        long first = (long) Math.ceil(from / minor);
        long last = (long) Math.floor(to / minor);
        for (long i = first; i <= last; i++) {
            float at = x + (float) ((i * minor - from) / perUnit);
            boolean major = i % 5L == 0L;
            c.rect(at, y + (major ? 8.0F : 13.0F), 1.0F, major ? 10.0F : 5.0F, ui.palette().divider());
            if (major) {
                c.text(Ui6Context.regular(), label.apply(i * minor), at + 4.0F, y, Ui6Tokens.type("micro").size(), ui.palette().faint());
            }
        }
    }

    /** The vertical line with a grip over a set of tracks. */
    public static void playhead(Ui6Canvas c, float x, float top, float bottom, int color) {
        c.rect(x - 0.75F, top, 1.5F, bottom - top, color);
        c.roundRect(x - 5.0F, top - 4.0F, 10.0F, 9.0F, 2.5F, color);
        c.triangle(x - 5.0F, top + 3.0F, x + 5.0F, top + 3.0F, x, top + 9.0F, 0.0F, color);
    }
}
