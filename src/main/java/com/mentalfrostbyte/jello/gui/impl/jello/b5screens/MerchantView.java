package com.mentalfrostbyte.jello.gui.impl.jello.b5screens;

import net.minecraft.client.gui.components.ScrollableLayout;

/**
 * What {@code mixin.b5screens.MerchantScreenMixin} adds to vanilla's trade screen for Trade Finder: how far the screen
 * was moved left to make room for the panel, and its scrolling list of trade rows.
 */
public interface MerchantView {
    /** GUI units the trade screen sits left of the middle; 0 when there is no panel. */
    int sigma$shift();

    /** The list of trade rows (one button per offer, in offer order); null until the offers came. */
    ScrollableLayout sigma$tradeArea();
}
