package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import org.jspecify.annotations.Nullable;

/**
 * A screen that is a page of the Jello Hub: a vanilla screen, or the root of a {@code SigmaScreenHost}. While
 * {@link JelloHub#shown} says so it draws {@link JelloHub#draw} first, in place of its own background, title and card,
 * and lays its content out in {@link JelloHub#pane}; anywhere else (the main menu) it draws as a screen of its own.
 */
public interface HubContent {
    /** The page it is, or null to stay a screen of its own. */
    @Nullable HubPage hubPage();

    /** A page opened from {@link #hubPage()} ("Mine"): its title, shown after a way back; null for the page itself. */
    default @Nullable String hubTitle() {
        return null;
    }

    /** The way back's words when it isn't the tab's ("Jobs"). */
    default @Nullable String hubBackLabel() {
        return null;
    }

    /** The arrow before {@link #hubTitle()} was clicked. */
    default void hubBack() {
        JelloHub.go(this.hubPage());
    }

    /** True for a page of fixed pixel sizes: past 1080p the whole page is drawn {@link JelloHub#zoom} times as big. */
    default boolean hubZooms() {
        return false;
    }

    /** True while a text field takes the keys, so the hub's own key types instead of closing. */
    default boolean hubTyping() {
        return false;
    }

    /** True while a question or a sheet lies over the page: the menu, the tabs and the search don't react. */
    default boolean hubModal() {
        return false;
    }
}
