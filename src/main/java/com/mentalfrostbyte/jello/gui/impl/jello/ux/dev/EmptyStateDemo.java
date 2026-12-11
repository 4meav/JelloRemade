package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;

/** TODO(release-remove): shows the {@link EmptyState} widget in a frosted side panel, as Maps' waypoint list would. */
public final class EmptyStateDemo extends Screen {
    private static final int W = 300;
    private static final int H = 380;

    public EmptyStateDemo() {
        super("UX empty state demo");
        // a computed layout: a saved one from another window size would misplace it
        this.setListening(false);
        UxRender.blur();
        this.addToList(new EmptyState(this, "empty", 40, (this.heightA - H) / 2, W, H, UxIcons.WAYPOINT, "No waypoints yet",
                "Save a spot to come back to it with one click.", "Add current position", PaletteIndex::addWaypointHere));
    }

    public static void open() {
        UxScreens.open(EmptyStateDemo::new);
    }

    @Override
    public void draw(float partialTicks) {
        UxRender.panel(40, (this.heightA - H) / 2.0F, W, H, 14, 1);
        super.draw(partialTicks);
    }

    @Override
    public void keyPressed(int key) {
        if (key == 256) {
            UxScreens.close();
        }
    }
}
