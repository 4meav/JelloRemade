package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.module.Module;

/**
 * What a Spotlight result can ask of the open search ({@code ingame.SpotlightScreen}): close it, start a key bind, put
 * text in the field, or rebuild the results after it changed something (a pin, a removed friend).
 */
public interface SpotlightHost {
    /** Closes the search; the result may open another screen right after. */
    void closeQuietly();

    /** Waits for the next key and binds it to {@code module}. */
    void startBind(Module module);

    /** Replaces the search text (caret at the end) and searches again. */
    void setQuery(String text);

    /** Rebuilds the index, keeping the query and, where it can, the selection. */
    void rebuild();
}
