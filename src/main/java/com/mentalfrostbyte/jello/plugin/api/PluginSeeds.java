package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;

/**
 * For plugins that work out a world's seed. Seeds go in, none come out: the seed the player typed for a server is theirs, and
 * nothing here tells a plugin what it is. Client thread only.
 */
public interface PluginSeeds {
    /**
     * Hands Jello the seed of the server being played. It is saved only when Jello has none for this server; a seed the player
     * set is never replaced ({@link #choice} lets them decide).
     */
    SeedOffer offer(long seed);

    /**
     * How many of the chunks the player explored in the Overworld look as {@code seed} would make them. The first call starts
     * comparing in the background; ask again (every frame is fine) until it is {@link SeedMatch#done}.
     */
    SeedMatch match(long seed);

    /**
     * Draws the choice between {@code seed} and the one the player already set for this server, with how well each fits, and a
     * button that uses the picked one. Draw it on a light panel while {@link #offer} answers {@link SeedOffer#KEPT}.
     *
     * @param chosen runs when the player pressed the button; {@link #offer} then tells which seed it was
     * @return its height
     */
    float choice(Ui6Context ui, float x, float y, float w, long seed, Runnable chosen);
}
