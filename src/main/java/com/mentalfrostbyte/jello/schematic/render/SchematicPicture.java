package com.mentalfrostbyte.jello.schematic.render;

import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import org.jspecify.annotations.Nullable;

/**
 * A schematic drawn with its real blocks inside a screen: every copy of a repeat, swapped blocks and all. Dragging turns
 * it, scrolling moves the camera closer. One per screen; it remembers how it was turned.
 */
public final class SchematicPicture {
    /** Draws {@code view} (null: just the sky) in a rounded box, and takes the drag and scroll over it. */
    public void draw(Ui6Context ui, Object id, @Nullable PlacementView view, float x, float y, float w, float h, float radius) {
        ui.canvas().roundRect(x, y, w, h, radius, 0xFF8FB8F5);
    }
}
