package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.jspecify.annotations.Nullable;

/**
 * Value controls. Each takes the current value and returns the new one (the same object holds nothing): call it every frame
 * and store what comes back.
 */
public final class Ui6Controls {
    public static final float TOGGLE_W = 34.0F;
    public static final float TOGGLE_H = 20.0F;

    private Ui6Controls() {
    }

    private static Ui6Input.State interact(Ui6Context ui, Object id, float x, float y, float w, float h) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        return state;
    }

    // ------------------------------------------------------------------------------------------------ toggle, checkbox, radio

    /** A 34 x 20 switch. */
    public static boolean toggle(Ui6Context ui, Object id, boolean on, float x, float y) {
        Ui6Input.State state = interact(ui, id, x, y, TOGGLE_W, TOGGLE_H);
        boolean value = state.clicked() != on;
        float t = ui.anim.value01(id, 1, value ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, TOGGLE_W, TOGGLE_H, 10.0F, Ui6Color.lerp(ui.palette().track(), Ui6Theme.accent(), t));
        float knobX = x + 10.0F + (TOGGLE_W - 20.0F) * t;
        c.shadow(knobX - 8.0F, y + 2.0F, 16.0F, 16.0F, 8.0F, Ui6Tokens.shadow("card"));
        c.circle(knobX, y + 10.0F, 8.0F, 0xFFFFFFFF);
        ui.focusRing(state, x, y, TOGGLE_W, TOGGLE_H, 10.0F);
        return value;
    }

    /** An 18 x 18 check box. */
    public static boolean checkbox(Ui6Context ui, Object id, boolean on, float x, float y) {
        Ui6Input.State state = interact(ui, id, x, y, 18.0F, 18.0F);
        boolean value = state.clicked() != on;
        float t = ui.anim.value01(id, 1, value ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, 18.0F, 18.0F, 5.0F, Ui6Color.withAlpha(Ui6Theme.accent(), t), 1.5F,
                Ui6Color.lerp(ui.palette().faint(), Ui6Theme.accent(), t));
        if (t > 0.01F) {
            Ui6Icon.CHECK.draw(c, x + 9.0F, y + 9.0F, 14.0F, Ui6Color.withAlpha(Ui6Theme.onAccent(), t));
        }

        ui.focusRing(state, x, y, 18.0F, 18.0F, 5.0F);
        return value;
    }

    /** An 18 x 18 radio button. True on the frame it was picked. */
    public static boolean radio(Ui6Context ui, Object id, boolean selected, float x, float y) {
        Ui6Input.State state = interact(ui, id, x, y, 18.0F, 18.0F);
        float t = ui.anim.value01(id, 1, selected || state.clicked() ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.ring(x + 9.0F, y + 9.0F, 9.0F, 1.5F, Ui6Color.lerp(ui.palette().faint(), Ui6Theme.accent(), t));
        if (t > 0.01F) {
            c.circle(x + 9.0F, y + 9.0F, 5.0F * t, Ui6Theme.accent());
        }

        ui.focusRing(state, x, y, 18.0F, 18.0F, 9.0F);
        return state.clicked();
    }

    // ------------------------------------------------------------------------------------------------ sliders

    /** A horizontal slider, 20 high. Drag or click the track; arrow keys move it by a twentieth while focused. */
    public static float slider(Ui6Context ui, Object id, float value, float min, float max, float x, float y, float w) {
        Ui6Input.State state = interact(ui, id, x, y, w, 20.0F);
        float fraction = fraction(value, min, max);
        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(id);
            fraction = clamp01((ui.input.pointerX() - x - 7.0F) / Math.max(1.0F, w - 14.0F));
        }

        for (var key : ui.input.keys(id)) {
            fraction = clamp01(fraction + (key.isRight() || key.isUp() ? 0.05F : key.isLeft() || key.isDown() ? -0.05F : 0.0F));
        }

        Ui6Canvas c = ui.canvas();
        float cy = y + 10.0F;
        float thumb = x + 7.0F + (w - 14.0F) * fraction;
        c.roundRect(x, cy - 2.0F, w, 4.0F, 2.0F, ui.palette().track());
        c.roundRect(x, cy - 2.0F, thumb - x, 4.0F, 2.0F, Ui6Theme.accent());
        thumb(ui, id, state, thumb, cy);
        ui.focusRing(state, x, y, w, 20.0F, 10.0F);
        return min + (max - min) * fraction;
    }

    /** A vertical slider, 20 wide, {@code max} at the top. */
    public static float verticalSlider(Ui6Context ui, Object id, float value, float min, float max, float x, float y, float h) {
        Ui6Input.State state = interact(ui, id, x, y, 20.0F, h);
        float fraction = fraction(value, min, max);
        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(id);
            fraction = 1.0F - clamp01((ui.input.pointerY() - y - 7.0F) / Math.max(1.0F, h - 14.0F));
        }

        for (var key : ui.input.keys(id)) {
            fraction = clamp01(fraction + (key.isUp() || key.isRight() ? 0.05F : key.isDown() || key.isLeft() ? -0.05F : 0.0F));
        }

        Ui6Canvas c = ui.canvas();
        float cx = x + 10.0F;
        float thumb = y + h - 7.0F - (h - 14.0F) * fraction;
        c.roundRect(cx - 2.0F, y, 4.0F, h, 2.0F, ui.palette().track());
        c.roundRect(cx - 2.0F, thumb, 4.0F, y + h - thumb, 2.0F, Ui6Theme.accent());
        thumb(ui, id, state, cx, thumb);
        ui.focusRing(state, x, y, 20.0F, h, 10.0F);
        return min + (max - min) * fraction;
    }

    private static void thumb(Ui6Context ui, Object id, Ui6Input.State state, float cx, float cy) {
        float grow = ui.hover(id, state.hovered() || state.held());
        float r = 7.0F + 1.0F * grow;
        Ui6Canvas c = ui.canvas();
        c.shadow(cx - r, cy - r, r * 2.0F, r * 2.0F, r, Ui6Tokens.shadow("card").withColor(0x40001628));
        c.circle(cx, cy, r, 0xFFFFFFFF);
        c.ring(cx, cy, r, 2.0F, Ui6Theme.accent());
    }

    private static float fraction(float value, float min, float max) {
        return max > min ? clamp01((value - min) / (max - min)) : 0.0F;
    }

    static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    // ------------------------------------------------------------------------------------------------ segmented and tabs

    /** A grey track with equal segments; the chosen one is a raised pill that slides. Returns the chosen index. */
    public static int segmented(Ui6Context ui, Object id, String[] labels, int selected, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        Ui6Palette p = ui.palette();
        float segment = (w - 4.0F) / labels.length;
        int chosen = selected;
        boolean[] hovered = new boolean[labels.length];
        for (int i = 0; i < labels.length; i++) {
            Ui6Input.State state = interact(ui, new Part(id, i), x + 2.0F + segment * i, y, segment, h);
            hovered[i] = state.hovered();
            if (state.clicked()) {
                chosen = i;
            }
        }

        c.roundRect(x, y, w, h, h * 0.5F, p.field());
        if (chosen >= 0 && chosen < labels.length) {
            float left = ui.anim.length(id, 1, segment * chosen, Ui6Context.slide());
            c.shadow(x + 2.0F + left, y + 2.0F, segment, h - 4.0F, h * 0.5F, Ui6Tokens.shadow("card"));
            c.roundRect(x + 2.0F + left, y + 2.0F, segment, h - 4.0F, h * 0.5F, p.raised());
        }

        float size = h >= 30.0F ? 12.5F : 11.5F;
        for (int i = 0; i < labels.length; i++) {
            int color = i == chosen ? p.ink() : hovered[i] ? p.ink() : p.muted();
            ui.textMiddle(Ui6Context.medium(), c.fit(Ui6Context.medium(), labels[i], size, segment - 6.0F),
                    x + 2.0F + segment * (i + 0.5F), y + h * 0.5F, size, color, Ui6Canvas.Align.CENTER);
        }

        return chosen;
    }

    /** Text tabs with an accent underline that slides. Returns the chosen index. */
    public static int tabs(Ui6Context ui, Object id, String[] labels, int selected, float x, float y, float h) {
        Ui6Canvas c = ui.canvas();
        Ui6Palette p = ui.palette();
        float size = 13.0F;
        float at = x;
        int chosen = selected;
        float underX = x;
        float underW = 0.0F;
        for (int i = 0; i < labels.length; i++) {
            float w = c.textWidth(Ui6Context.medium(), labels[i], size);
            Ui6Input.State state = interact(ui, new Part(id, i), at - 8.0F, y, w + 16.0F, h);
            if (state.clicked()) {
                chosen = i;
            }

            boolean on = i == chosen;
            ui.textMiddle(Ui6Context.medium(), labels[i], at, y + h * 0.5F, size, on || state.hovered() ? p.ink() : p.muted());
            if (on) {
                underX = at;
                underW = w;
            }

            ui.focusRing(state, at - 8.0F, y, w + 16.0F, h, 8.0F);
            at += w + 20.0F;
        }

        float lineX = ui.anim.length(id, 1, underX, Ui6Context.slide());
        float lineW = ui.anim.length(id, 2, underW, Ui6Context.slide());
        c.roundRect(lineX, y + h - 2.0F, lineW, 2.0F, 1.0F, Ui6Theme.accent());
        return chosen;
    }

    // ------------------------------------------------------------------------------------------------ chips

    public static float chipWidth(Ui6Context ui, String label, @Nullable String count) {
        float w = ui.textWidth(Ui6Context.medium(), label, 11.5F) + 20.0F;
        return count == null ? w : w + ui.textWidth(Ui6Context.regular(), count, 11.0F) + 5.0F;
    }

    /** A filter pill, 24 high, with an optional count. True on the frame it was clicked. */
    public static boolean chip(Ui6Context ui, Object id, String label, @Nullable String count, boolean selected,
                               float x, float y) {
        float w = chipWidth(ui, label, count);
        Ui6Input.State state = interact(ui, id, x, y, w, 24.0F);
        Ui6Palette p = ui.palette();
        Ui6Canvas c = ui.canvas();
        float t = ui.anim.value01(id, 1, selected ? 1.0F : 0.0F, Ui6Context.slide());
        c.roundRect(x, y, w, 24.0F, 12.0F, Ui6Color.lerp(p.field(), Ui6Theme.accent(), t));
        c.roundRect(x, y, w, 24.0F, 12.0F, Ui6Color.mulAlpha(p.hover(), ui.hover(id, state.hovered())));
        int ink = Ui6Color.lerp(p.ink(), Ui6Theme.onAccent(), t);
        float labelW = ui.textMiddle(Ui6Context.medium(), label, x + 10.0F, y + 12.0F, 11.5F, ink);
        if (count != null) {
            ui.textMiddle(Ui6Context.regular(), count, x + 15.0F + labelW, y + 12.0F, 11.0F,
                    Ui6Color.mulAlpha(ink, 0.65F));
        }

        ui.focusRing(state, x, y, w, 24.0F, 12.0F);
        return state.clicked();
    }

    // ------------------------------------------------------------------------------------------------ progress

    /** A pill progress bar, {@code fraction} 0 to 1. */
    public static void progress(Ui6Context ui, float x, float y, float w, float h, float fraction) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, h * 0.5F, ui.palette().track());
        float filled = w * clamp01(fraction);
        if (filled > 0.0F) {
            c.roundRect(x, y, Math.max(filled, h), h, h * 0.5F, Ui6Theme.accent());
        }
    }

    public static void progressRing(Ui6Context ui, float cx, float cy, float radius, float width, float fraction) {
        Ui6Canvas c = ui.canvas();
        c.ring(cx, cy, radius, width, ui.palette().track());
        c.arc(cx, cy, radius, width, 0.0F, 360.0F * clamp01(fraction), Ui6Theme.accent());
    }

    /** A turning arc for "working, no idea how long". */
    public static void spinner(Ui6Context ui, float cx, float cy, float radius, float width) {
        float turn = (ui.millis() % 1100L) / 1100.0F * 360.0F;
        ui.canvas().arc(cx, cy, radius, width, turn, 260.0F, Ui6Theme.accent());
    }

    /** The id of one part of a composite widget. */
    record Part(Object id, int index) {
    }
}
