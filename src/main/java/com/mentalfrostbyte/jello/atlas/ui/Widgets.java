package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;

import java.util.function.DoubleConsumer;


/** The boards' controls: round buttons, pill labels, chips, switches, segmented controls and sliders. */
public final class Widgets {
    private final Ui6Anim anim = new Ui6Anim();
    private final Hits hits;

    public Widgets(Hits hits) {
        this.hits = hits;
    }

    public Ui6Anim anim() {
        return this.anim;
    }

    /** A value that eases towards {@code target}. */
    public float ease(Object id, String slot, float target) {
        return this.anim.value(id, slot.hashCode(), target, Spring.SNAPPY);
    }

    /** The white 36 px round map button. */
    public void roundButton(Paint p, Object id, float x, float y, String icon, int iconColor, Runnable click) {
        boolean hover = this.hits.hover(id);
        float press = this.ease(id, "press", this.hits.pressed(id) ? 0.93F : 1);
        p.push();
        p.scaleAbout(press, x + 18, y + 18);
        p.shadow(x, y, 36, 36, 18, Style.Elevation.CARD);
        p.circle(x + 18, y + 18, 18, hover ? Style.card() : Style.card(0.94F));
        p.icon(icon, x + 9, y + 9, 18, iconColor, 2);
        p.pop();
        this.hits.add(id, x, y, 36, 36).click(click);
    }

    /** A white map label pill, its left edge at x, centred on cy. Returns its width. */
    public float label(Paint p, String text, float x, float cy, int fill, int color) {
        float w = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
        p.shadow(x, cy - 11, w, 22, 11, Style.Elevation.CARD);
        p.round(x, cy - 11, w, 22, 11, fill);
        p.mid(text, x + 9, cy, 12, color, Paint.Weight.MEDIUM);
        return w;
    }

    /** A frosted-looking pill over the map. */
    public void pill(Paint p, float x, float y, float w, float h) {
        p.shadow(x, y, w, h, h / 2, Style.Elevation.CARD);
        p.round(x, y, w, h, h / 2, Style.panel(0.9F), 1, Style.card(0.25F));
    }

    /** A dimension or filter chip; returns its width. */
    public float chip(Paint p, Object id, float x, float y, float h, String label, String count, boolean on, int onColor,
                      int onText, Runnable click) {
        float textW = p.textWidth(label, 13, on ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
        float countW = count == null ? 0 : p.textWidth(count, 11, Paint.Weight.LIGHT) + 4;
        float w = textW + countW + 22;
        int fill = on ? onColor : this.hits.hover(id) ? Style.wash(0.1F) : Style.wash(0.05F);
        p.round(x, y, w, h, h / 2, fill);
        int color = on ? onText : Style.ink();
        p.mid(label, x + 11, y + h / 2, 13, color, on ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
        if (count != null) {
            p.mid(count, x + 15 + textW, y + h / 2 + 0.5F, 11, Ui6Color.mulAlpha(color, 0.7F), Paint.Weight.LIGHT);
        }
        this.hits.add(id, x, y, w, h).click(click);
        return w;
    }

    /** The 34×20 switch with its right edge at {@code right}. */
    public void toggle(Paint p, Object id, float right, float cy, boolean on) {
        float t = this.ease(id, "toggle", on ? 1 : 0);
        float x = right - 34;
        p.round(x, cy - 10, 34, 20, 10, Ui6Color.lerp(Style.wash(0.2F), Style.accent(), t));
        p.circle(x + 10 + 14 * t, cy, 8, Style.card());
    }

    /** A segmented control of equal parts; returns nothing, calls {@code pick} with the index. */
    public void segmented(Paint p, String id, float x, float y, float w, float h, String[] labels, int selected,
                          java.util.function.IntConsumer pick) {
        p.round(x, y, w, h, h / 2, Style.wash(0.063F));
        float part = (w - 4) / labels.length;
        float at = this.ease(id, "seg", selected);
        p.shadow(x + 2 + at * part, y + 2, part, h - 4, (h - 4) / 2, Style.Elevation.KNOB);
        p.round(x + 2 + at * part, y + 2, part, h - 4, (h - 4) / 2, Style.card());
        for (int i = 0; i < labels.length; i++) {
            p.mid(labels[i], x + 2 + part * (i + 0.5F), y + h / 2, 12, i == selected ? Style.ink() : Style.ink2(),
                    i == selected ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            int index = i;
            this.hits.add(id + i, x + 2 + part * i, y, part, h).click(() -> pick.accept(index));
        }
    }

    /** A horizontal slider: a 4 px track, filled to the knob. */
    public void slider(Paint p, String id, float x, float cy, float w, float value, DoubleConsumer change) {
        float v = Math.max(0, Math.min(1, value));
        p.round(x, cy - 2, w, 4, 2, Style.wash(0.12F));
        p.round(x, cy - 2, w * v, 4, 2, Style.accent());
        p.shadow(x + w * v - 8, cy - 8, 16, 16, 8, Style.Elevation.KNOB);
        p.circle(x + w * v, cy, 8, Style.card());
        this.hits.add(id, x - 8, cy - 11, w + 16, 22).drag((mx, my) -> change.accept(Math.max(0, Math.min(1, (mx - x) / w))));
    }

    /** A filled button with an optional icon; returns its width. */
    public float button(Paint p, Object id, float x, float y, float h, String icon, String label, int fill, int color, Runnable click) {
        float w = p.textWidth(label, 13, Paint.Weight.MEDIUM) + (icon == null ? 28 : 44);
        this.button(p, id, x, y, w, h, icon, label, fill, color, click);
        return w;
    }

    public void button(Paint p, Object id, float x, float y, float w, float h, String icon, String label, int fill, int color, Runnable click) {
        boolean hover = this.hits.hover(id);
        float press = this.ease(id, "press", this.hits.pressed(id) ? 0.96F : 1);
        p.push();
        p.scaleAbout(press, x + w / 2, y + h / 2);
        if ((fill >>> 24) == 0xFF && fill != Style.card()) {
            p.shadow(x, y, w, h, h / 2, Style.Elevation.ACCENT);
        }
        p.round(x, y, w, h, h / 2, hover ? Ui6Color.lerp(fill, fill | 0xFF000000, 0.15F) : fill);
        float textW = p.textWidth(label, 13, Paint.Weight.MEDIUM);
        float total = textW + (icon == null ? 0 : 19);
        float at = x + (w - total) / 2;
        if (icon != null) {
            p.icon(icon, at, y + h / 2 - 7, 14, color, 2);
            at += 19;
        }
        p.mid(label, at, y + h / 2, 13, color, Paint.Weight.MEDIUM);
        p.pop();
        this.hits.add(id, x, y, w, h).click(click);
    }

    /** A small uppercase section header. */
    public void section(Paint p, String text, float x, float cy) {
        p.tracked(text.toUpperCase(java.util.Locale.ROOT), x, cy, 11, Style.ink3(), Paint.Weight.MEDIUM, 1.0F);
    }
}
