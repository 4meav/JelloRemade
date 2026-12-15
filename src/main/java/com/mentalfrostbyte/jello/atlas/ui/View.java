package com.mentalfrostbyte.jello.atlas.ui;

/** One of the Atlas's boards: the side panel and what the map pane shows. */
abstract class View {
    protected final AtlasScreen screen;

    View(AtlasScreen screen) {
        this.screen = screen;
    }

    /** The side panel inside (x, y, w, h). */
    abstract void side(Paint p, float x, float y, float w, float h);

    /** The map pane inside (x, y, w, h); clipped to it by the caller. */
    abstract void pane(Paint p, float x, float y, float w, float h);

    /** The end of the header's subtitle, after the world's name. */
    abstract String subtitle();

    float sideWidth() {
        return 316;
    }

    /** Called when the screen switches to this view. */
    void opened() {
    }

    /** Keys the view handles itself, before the screen's shortcuts. */
    boolean key(int key) {
        return false;
    }
}
