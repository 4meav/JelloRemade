package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;

import java.util.function.DoubleConsumer;


/**
 * The boards' controls. Pill buttons, switches, segmented controls and sliders are the UI 6 kit's widgets; what the kit
 * does not have (round map buttons, map labels, the boards' larger chips, buttons with the ping icon or a tinted
 * fill) is drawn here from the same tokens.
 */
public final class Widgets {
    private final Ui6Anim anim = new Ui6Anim();
    private final Hits hits;
    private final Ui6Context ui;

    public Widgets(Hits hits, Ui6Context ui) {
        this.hits = hits;
        this.ui = ui;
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

    /** The kit's switch with its right edge at {@code right}. */
    public void toggle(Paint p, Object id, float right, float cy, boolean on, Runnable flip) {
        boolean now = p.kit(this.ui, () -> Ui6Controls.toggle(this.ui, id, on, right - Ui6Controls.toggleWidth(),
                cy - Ui6Controls.toggleHeight() / 2));
        if (now != on) {
            flip.run();
        }
    }

    /** The kit's segmented control; {@code pick} hears the new index. */
    public void segmented(Paint p, String id, float x, float y, float w, float h, String[] labels, int selected,
                          java.util.function.IntConsumer pick) {
        int chosen = p.kit(this.ui, () -> Ui6Controls.segmented(this.ui, id, labels, selected, x, y, w, h));
        if (chosen != selected) {
            pick.accept(chosen);
        }
    }

    /** The kit's horizontal slider, centred on cy; values run 0 to 1. */
    public void slider(Paint p, String id, float x, float cy, float w, float value, DoubleConsumer change) {
        float from = Math.max(0, Math.min(1, value));
        float to = p.kit(this.ui, () -> Ui6Controls.slider(this.ui, id, from, 0, 1, x, cy - 10, w));
        if (Math.abs(to - from) > 1.0E-4F) {
            change.accept(to);
        }
    }

    /** The kit's button; {@code icon} is one of play, stop, plus, copy, folder, download, sync, or null. */
    public void button(Paint p, Object id, float x, float y, float w, float h, String icon, String label, ButtonKind kind,
                       Runnable click) {
        Ui6Icon glyph = glyph(icon);
        if (p.kit(this.ui, () -> Ui6Widgets.button(this.ui, id, glyph, label, x, y, w, h, kind))) {
            click.run();
        }
    }

    /** The same at the width the kit gives its label; returns that width. */
    public float button(Paint p, Object id, float x, float y, float h, String icon, String label, ButtonKind kind,
                        Runnable click) {
        float w = Ui6Widgets.buttonWidth(this.ui, glyph(icon), label, h);
        this.button(p, id, x, y, w, h, icon, label, kind, click);
        return w;
    }

    private static Ui6Icon glyph(String icon) {
        return icon == null ? null : switch (icon) {
            case "play" -> Ui6Icon.PLAY;
            case "stop" -> Ui6Icon.STOP;
            case "plus" -> Ui6Icon.PLUS;
            case "copy" -> Ui6Icon.COPY;
            case "folder" -> Ui6Icon.FOLDER;
            case "download" -> Ui6Icon.DOWNLOAD;
            case "sync" -> Ui6Icon.SYNC;
            default -> throw new IllegalArgumentException("no kit icon for " + icon);
        };
    }

    /** A pill button the kit has none for: a tinted accent fill, or the ping icon. */
    public void tinted(Paint p, Object id, float x, float y, float w, float h, String icon, String label, int fill, int color,
                       Runnable click) {
        boolean hover = this.hits.hover(id);
        float press = this.ease(id, "press", this.hits.pressed(id) ? 0.96F : 1);
        p.push();
        p.scaleAbout(press, x + w / 2, y + h / 2);
        if ((fill >>> 24) == 0xFF) {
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
