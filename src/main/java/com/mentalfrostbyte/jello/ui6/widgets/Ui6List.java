package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mojang.blaze3d.platform.cursor.CursorTypes;

/**
 * A scrolling list of equal rows with hover and selection. Only the rows in view are drawn, so it can be long. The list
 * paints the row backgrounds; {@link Row} draws what is in them.
 */
public final class Ui6List {
    /** Draws one row's content. {@code state.rightClicked()} is the hook for a context menu. */
    @FunctionalInterface
    public interface Row {
        void draw(int index, Ui6Rect row, Ui6Input.State state, boolean selected);
    }

    private record RowId(Object list, int index) {
    }

    private Ui6List() {
    }

    /**
     * @param selected the selected row, or -1
     * @return the row clicked this frame, or -1
     */
    public static int draw(Ui6Context ui, Object id, float x, float y, float w, float h, int count, float rowHeight,
                           int selected, Row row) {
        Ui6Scroll scroll = Ui6Scroll.of(ui, id);
        float offset = scroll.begin(ui, id, x, y, w, h, count * rowHeight);
        int first = Math.max(0, (int) (offset / rowHeight));
        int last = Math.min(count - 1, (int) ((offset + h) / rowHeight));
        int clicked = -1;
        for (int i = first; i <= last; i++) {
            Ui6Rect rect = new Ui6Rect(x, y + i * rowHeight - offset, w, rowHeight);
            RowId rowId = new RowId(id, i);
            Ui6Input.State state = ui.input.widget(rowId, rect.x(), rect.y(), rect.w(), rect.h(), false);
            if (state.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            if (state.clicked()) {
                clicked = i;
            }

            boolean on = i == selected || i == clicked;
            highlight(ui, rowId, rect, on, state.hovered());
            row.draw(i, rect, state, on);
        }

        scroll.end(ui);
        return clicked;
    }

    /** The background of a selectable row, for lists laid out by hand. */
    public static void highlight(Ui6Context ui, Object id, Ui6Rect rect, boolean selected, boolean hovered) {
        float hover = ui.hover(id, hovered);
        if (selected) {
            ui.canvas().roundRect(rect.x(), rect.y(), rect.w(), rect.h(), Ui6Tokens.radius("row"), ui.palette().selected());
        }

        if (hover > 0.01F) {
            ui.canvas().roundRect(rect.x(), rect.y(), rect.w(), rect.h(), Ui6Tokens.radius("row"), Ui6Color.mulAlpha(ui.palette().hover(), hover));
        }
    }
}
