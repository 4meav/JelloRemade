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
    private Ui6Controls() {
    }

    /** {@code size.toggleWidth}. */
    public static float toggleWidth() {
        return Ui6Tokens.size("toggleWidth");
    }

    /** {@code size.toggleHeight}. */
    public static float toggleHeight() {
        return Ui6Tokens.size("toggleHeight");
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
        float w = toggleWidth();
        float h = toggleHeight();
        float knob = Ui6Tokens.size("toggleKnob");
        Ui6Input.State state = interact(ui, id, x, y, w, h);
        boolean value = state.clicked() != on;
        float t = ui.anim.value01(id, 1, value ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, h * 0.5F, Ui6Color.lerp(ui.palette().track(), Ui6Theme.accent(), t));
        float knobX = x + h * 0.5F + (w - h) * t;
        float knobY = y + h * 0.5F;
        c.shadow(knobX - knob * 0.5F, knobY - knob * 0.5F, knob, knob, knob * 0.5F, Ui6Tokens.shadow("knob"));
        c.circle(knobX, knobY, knob * 0.5F, Ui6Tokens.color("knob"));
        ui.focusRing(state, x, y, w, h, h * 0.5F);
        return value;
    }

    public static boolean checkbox(Ui6Context ui, Object id, boolean on, float x, float y) {
        float size = Ui6Tokens.size("check");
        float radius = Math.min(Ui6Tokens.radius("checkbox"), size * 0.5F);
        Ui6Input.State state = interact(ui, id, x, y, size, size);
        boolean value = state.clicked() != on;
        float t = ui.anim.value01(id, 1, value ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, size, size, radius, Ui6Color.withAlpha(Ui6Theme.accent(), t), Ui6Tokens.size("fieldBorder"),
                Ui6Color.lerp(ui.palette().faint(), Ui6Theme.accent(), t));
        if (t > 0.01F) {
            Ui6Icon.CHECK.draw(c, x + size * 0.5F, y + size * 0.5F, size * 0.78F, Ui6Color.withAlpha(Ui6Theme.onAccent(), t));
        }

        ui.focusRing(state, x, y, size, size, radius);
        return value;
    }

    public static boolean radio(Ui6Context ui, Object id, boolean selected, float x, float y) {
        float size = Ui6Tokens.size("check");
        float r = size * 0.5F;
        Ui6Input.State state = interact(ui, id, x, y, size, size);
        float t = ui.anim.value01(id, 1, selected || state.clicked() ? 1.0F : 0.0F, Ui6Context.slide());
        Ui6Canvas c = ui.canvas();
        c.ring(x + r, y + r, r, Ui6Tokens.size("fieldBorder"), Ui6Color.lerp(ui.palette().faint(), Ui6Theme.accent(), t));
        if (t > 0.01F) {
            c.circle(x + r, y + r, size * 0.28F * t, Ui6Theme.accent());
        }

        ui.focusRing(state, x, y, size, size, r);
        return state.clicked();
    }

    // ------------------------------------------------------------------------------------------------ sliders

    /** A horizontal slider, 20 high. Drag or click the track; arrow keys move it by a twentieth while focused. */
    public static float slider(Ui6Context ui, Object id, float value, float min, float max, float x, float y, float w) {
        Ui6Input.State state = interact(ui, id, x, y, w, 20.0F);
        float fraction = fraction(value, min, max);
        float knob = Ui6Tokens.size("sliderKnob");
        float track = Ui6Tokens.size("sliderTrack");
        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(id);
            fraction = clamp01((ui.input.pointerX() - x - knob * 0.5F) / Math.max(1.0F, w - knob));
        }

        for (var key : ui.input.keys(id)) {
            fraction = clamp01(fraction + (key.isRight() || key.isUp() ? 0.05F : key.isLeft() || key.isDown() ? -0.05F : 0.0F));
        }

        Ui6Canvas c = ui.canvas();
        float cy = y + 10.0F;
        float thumb = x + knob * 0.5F + (w - knob) * fraction;
        c.roundRect(x, cy - track * 0.5F, w, track, track * 0.5F, ui.palette().track());
        c.roundRect(x, cy - track * 0.5F, thumb - x, track, track * 0.5F, Ui6Theme.accent());
        thumb(ui, id, state, thumb, cy);
        ui.focusRing(state, x, y, w, 20.0F, 10.0F);
        return min + (max - min) * fraction;
    }

    /** A vertical slider, 20 wide, {@code max} at the top. */
    public static float verticalSlider(Ui6Context ui, Object id, float value, float min, float max, float x, float y, float h) {
        Ui6Input.State state = interact(ui, id, x, y, 20.0F, h);
        float fraction = fraction(value, min, max);
        float knob = Ui6Tokens.size("sliderKnob");
        float track = Ui6Tokens.size("sliderTrack");
        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(id);
            fraction = 1.0F - clamp01((ui.input.pointerY() - y - knob * 0.5F) / Math.max(1.0F, h - knob));
        }

        for (var key : ui.input.keys(id)) {
            fraction = clamp01(fraction + (key.isUp() || key.isRight() ? 0.05F : key.isDown() || key.isLeft() ? -0.05F : 0.0F));
        }

        Ui6Canvas c = ui.canvas();
        float cx = x + 10.0F;
        float thumb = y + h - knob * 0.5F - (h - knob) * fraction;
        c.roundRect(cx - track * 0.5F, y, track, h, track * 0.5F, ui.palette().track());
        c.roundRect(cx - track * 0.5F, thumb, track, y + h - thumb, track * 0.5F, Ui6Theme.accent());
        thumb(ui, id, state, cx, thumb);
        ui.focusRing(state, x, y, 20.0F, h, 10.0F);
        return min + (max - min) * fraction;
    }

    private static void thumb(Ui6Context ui, Object id, Ui6Input.State state, float cx, float cy) {
        float grow = ui.hover(id, state.hovered() || state.held());
        float r = Ui6Tokens.size("sliderKnob") * 0.5F + grow;
        Ui6Canvas c = ui.canvas();
        c.shadow(cx - r, cy - r, r * 2.0F, r * 2.0F, r, Ui6Tokens.shadow("knob"));
        c.circle(cx, cy, r, Ui6Tokens.color("knob"));
        c.ring(cx, cy, r, Ui6Tokens.size("sliderRing"), Ui6Theme.accent()); // no ring in Jello 5 (width 0)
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

        float radius = Math.min(Ui6Tokens.radius("segmented"), h * 0.5F);
        float inner = Math.max(0.0F, radius - 2.0F);
        c.roundRect(x, y, w, h, radius, p.field());
        if (chosen >= 0 && chosen < labels.length) {
            float left = ui.anim.length(id, 1, segment * chosen, Ui6Context.slide());
            c.shadow(x + 2.0F + left, y + 2.0F, segment, h - 4.0F, inner, Ui6Tokens.shadow("card"));
            c.roundRect(x + 2.0F + left, y + 2.0F, segment, h - 4.0F, inner, p.raised());
        }

        float size = Ui6Tokens.type("control").size() - (h >= 30.0F ? 0.0F : 1.0F);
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
        float size = Ui6Tokens.type("tab").size();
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
        float line = Ui6Tokens.size("tabLine");
        c.roundRect(lineX, y + h - line, lineW, line, line * 0.5F, Ui6Theme.accent());
        return chosen;
    }

    // ------------------------------------------------------------------------------------------------ chips

    public static float chipWidth(Ui6Context ui, String label, @Nullable String count) {
        float w = ui.textWidth(Ui6Context.medium(), label, chipText()) + 20.0F;
        return count == null ? w : w + ui.textWidth(Ui6Context.regular(), count, Ui6Tokens.type("small").size()) + 5.0F;
    }

    /** A filter pill, 24 high, with an optional count. True on the frame it was clicked. */
    public static boolean chip(Ui6Context ui, Object id, String label, @Nullable String count, boolean selected,
                               float x, float y) {
        float w = chipWidth(ui, label, count);
        float h = Ui6Tokens.size("chipHeight");
        float radius = Math.min(Ui6Tokens.radius("chip"), h * 0.5F);
        Ui6Input.State state = interact(ui, id, x, y, w, h);
        Ui6Palette p = ui.palette();
        Ui6Canvas c = ui.canvas();
        float t = ui.anim.value01(id, 1, selected ? 1.0F : 0.0F, Ui6Context.slide());
        c.roundRect(x, y, w, h, radius, Ui6Color.lerp(p.field(), Ui6Theme.accent(), t));
        c.roundRect(x, y, w, h, radius, Ui6Color.mulAlpha(p.hover(), ui.hover(id, state.hovered())));
        int ink = Ui6Color.lerp(p.ink(), Ui6Theme.onAccent(), t);
        float labelW = ui.textMiddle(Ui6Context.medium(), label, x + 10.0F, y + h * 0.5F, chipText(), ink);
        if (count != null) {
            ui.textMiddle(Ui6Context.regular(), count, x + 15.0F + labelW, y + h * 0.5F, Ui6Tokens.type("small").size(),
                    Ui6Color.mulAlpha(ink, 0.65F));
        }

        ui.focusRing(state, x, y, w, h, radius);
        return state.clicked();
    }

    private static float chipText() {
        return Ui6Tokens.type("control").size() - 1.0F;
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
