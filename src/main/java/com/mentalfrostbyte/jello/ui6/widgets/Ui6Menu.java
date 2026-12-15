package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mojang.blaze3d.platform.cursor.CursorTypes;

import java.util.List;

/**
 * The screen's popup menu ({@code ui.menu()}), for context menus and dropdowns. It draws itself on top of everything; a
 * click outside, a second right click or Escape closes it.
 */
public final class Ui6Menu {

    private record Key(int opened) {
    }

    private record Row(int opened, int index) {
    }

    private record Drop(Object id) {
    }

    private static final class Pending {
        private int value = -1;
    }

    private List<Ui6MenuItem> items = List.of();
    private float x;
    private float y;
    private float minWidth;
    private boolean open;
    private int opened;

    public void open(float atX, float atY, List<Ui6MenuItem> entries) {
        this.open(atX, atY, 160.0F, entries);
    }

    public void open(float atX, float atY, float width, List<Ui6MenuItem> entries) {
        this.x = atX;
        this.y = atY;
        this.minWidth = width;
        this.items = entries;
        this.open = true;
        this.opened++;
    }

    public void close() {
        this.open = false;
    }

    public boolean isOpen() {
        return this.open;
    }

    void draw(Ui6Context ui) {
        if (this.items.isEmpty()) {
            return;
        }

        Key key = new Key(this.opened);
        float t = ui.anim.appear(key, 0, this.open, Ui6Tokens.spring("snappy"));
        if (!this.open && t <= 0.01F) {
            return;
        }

        Ui6Canvas c = ui.canvas();
        float rowHeight = Ui6Tokens.size("menuRow");
        float rowRadius = Ui6Tokens.radius("row");
        float radius = Ui6Tokens.radius("menu");
        float text = Ui6Tokens.type("control").size();
        float small = Ui6Tokens.type("small").size();
        float w = this.minWidth;
        for (Ui6MenuItem item : this.items) {
            float need = ui.textWidth(Ui6Context.medium(), item.label(), text) + 34.0F
                    + (item.icon() != null ? 22.0F : 0.0F) + (item.checked() ? 20.0F : 0.0F)
                    + (item.hint() != null ? ui.textWidth(Ui6Context.regular(), item.hint(), small) + 16.0F : 0.0F);
            w = Math.max(w, need);
        }

        float h = this.items.size() * rowHeight + 10.0F;
        float left = Math.max(6.0F, Math.min(this.x, ui.width() - w - 6.0F));
        float top = this.y + h > ui.height() - 6.0F ? Math.max(6.0F, this.y - h) : this.y;

        boolean live = this.open;
        if (live) {
            Ui6Input.State outside = ui.input.block("ui6.menu.outside", 0.0F, 0.0F, ui.width(), ui.height());
            ui.input.block("ui6.menu.panel", left, top, w, h);
            ui.input.escapable("ui6.menu.panel");
            if (outside.clicked() || outside.rightClicked() || ui.input.escaped("ui6.menu.panel")) {
                this.close();
            }
        }

        Ui6Palette p = ui.palette();
        c.push();
        c.opacity(t);
        c.scaleAbout(0.95F + 0.05F * t, left, top);
        c.shadow(left, top, w, h, radius, Ui6Tokens.shadow("popover"));
        c.roundRect(left, top, w, h, radius, p.surface(), 1.0F, p.divider());
        for (int i = 0; i < this.items.size(); i++) {
            Ui6MenuItem item = this.items.get(i);
            float rowY = top + 5.0F + rowHeight * i;
            Row row = new Row(this.opened, i);
            boolean hovered = false;
            if (live) {
                Ui6Input.State state = ui.input.widget(row, left + 5.0F, rowY, w - 10.0F, rowHeight, false);
                hovered = state.hovered();
                if (hovered) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                }

                if (state.clicked()) {
                    this.close();
                    item.action().run();
                }
            }

            int ink = item.danger() ? p.danger() : p.ink();
            if (hovered) {
                c.roundRect(left + 5.0F, rowY, w - 10.0F, rowHeight, rowRadius, item.danger() ? p.danger() : Ui6Theme.accent());
                ink = item.danger() ? Ui6Tokens.color("onDark") : Ui6Theme.onAccent();
            }

            float at = left + 15.0F;
            float cy = rowY + rowHeight * 0.5F;
            if (item.icon() != null) {
                item.icon().draw(c, at + 6.0F, cy, 13.0F, ink);
                at += 22.0F;
            }

            ui.textMiddle(Ui6Context.medium(), item.label(), at, cy, text, ink);
            float right = left + w - 15.0F;
            if (item.checked()) {
                Ui6Icon.CHECK.draw(c, right - 6.0F, cy, 13.0F, hovered ? ink : Ui6Theme.accent());
                right -= 20.0F;
            }

            if (item.hint() != null) {
                ui.textMiddle(Ui6Context.regular(), item.hint(), right, cy, small, Ui6Color.mulAlpha(ink, 0.6F),
                        Ui6Canvas.Align.RIGHT);
            }
        }

        c.pop();
    }

    /**
     * A pill showing the chosen option; clicking it opens the menu of all of them.
     *
     * @return the chosen index (the new one on the frame after a pick)
     */
    public static int dropdown(Ui6Context ui, Object id, String[] options, int selected, float x, float y, float w, float h) {
        Pending pending = ui.state(new Drop(id), Pending::new);
        int value = selected;
        if (pending.value >= 0 && pending.value < options.length) {
            value = pending.value;
            pending.value = -1;
        }

        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Palette p = ui.palette();
        Ui6Canvas c = ui.canvas();
        float radius = Math.min(Ui6Tokens.radius("button"), h * 0.5F);
        float text = Ui6Tokens.type("control").size() - 0.5F;
        c.roundRect(x, y, w, h, radius, p.surface(), 1.0F, p.divider());
        c.roundRect(x, y, w, h, radius, Ui6Color.mulAlpha(p.hover(), ui.hover(id, state.hovered())));
        String label = value >= 0 && value < options.length ? options[value] : "";
        ui.textMiddle(Ui6Context.medium(), c.fit(Ui6Context.medium(), label, text, w - 34.0F), x + 12.0F, y + h * 0.5F,
                text, p.ink());
        Ui6Icon.CHEVRON_DOWN.draw(c, x + w - 15.0F, y + h * 0.5F, 11.0F, p.muted());
        ui.focusRing(state, x, y, w, h, radius);

        if (state.clicked()) {
            java.util.List<Ui6MenuItem> entries = new java.util.ArrayList<>();
            for (int i = 0; i < options.length; i++) {
                int index = i;
                entries.add(Ui6MenuItem.of(options[i], () -> pending.value = index).asChecked(i == value));
            }

            ui.menu().open(x, y + h + 4.0F, w, entries);
        }

        return value;
    }
}
