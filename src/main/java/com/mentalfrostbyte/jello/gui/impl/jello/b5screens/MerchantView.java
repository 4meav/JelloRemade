package com.mentalfrostbyte.jello.gui.impl.jello.b5screens;

/**
 * What {@code mixin.b5screens.MerchantScreenMixin} adds to vanilla's trade screen for Trade Finder: how far the screen
 * was moved left to make room for the panel, and which trade is at the top of its list.
 */
public interface MerchantView {
    /** GUI units the trade screen sits left of the middle; 0 when there is no panel. */
    int sigma$shift();

    /** The index of the offer shown in the first of the seven trade rows. */
    int sigma$scrollOff();
}
