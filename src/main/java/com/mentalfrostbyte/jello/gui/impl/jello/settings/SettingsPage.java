package com.mentalfrostbyte.jello.gui.impl.jello.settings;

/**
 * A Jello Settings category that draws its own content instead of rows (Visuals, Plugins). The screen gives the page
 * its place, its fade and the mouse; positions are window pixels.
 */
interface SettingsPage {
    /**
     * Sizes the page for the window ({@code k}: 0 at 854x480 to 1 at 1920x1080 and up) and the content's width; returns
     * its height, counted from where {@link #draw} puts its top.
     */
    int measure(float k, int width);

    /** The page with its top-left at ({@code x}, {@code top}); {@code hover} false while something covers it. */
    void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover);

    /** A click at the page (after it was drawn). True when it was used. */
    boolean click(int mouseX, int mouseY);

    /**
     * True when the page draws its own heading: {@link #draw} then gets the card's top instead of the rows' top, and the
     * screen draws no name and description.
     */
    default boolean ownHeading() {
        return false;
    }

    /** Height kept at the card's bottom for a bar the page draws outside the scrolling content; 0 for none. */
    default int footer() {
        return 0;
    }

    /** Draws the bottom bar ({@link #footer}) above {@code cardBottom}, not scrolled. */
    default void drawFooter(int x, int right, int cardBottom, float alpha, int mouseX, int mouseY, boolean hover) {
    }

    /** A click on the bottom bar. True when it was used. */
    default boolean clickFooter(int mouseX, int mouseY) {
        return false;
    }

    /** A key while the page is shown (Esc goes back from a sub-page). True when it was used. */
    default boolean keyPressed(int keyCode) {
        return false;
    }

    /** True once after the page switched to another view: the screen scrolls back to the top and fades it in. */
    default boolean takeViewChange() {
        return false;
    }

    /** A dot beside the category's name: 0 for none, else its colour. */
    default int dot() {
        return 0;
    }
}
