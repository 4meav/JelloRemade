package com.mentalfrostbyte.jello.i18n;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Text drawn cut short, for the overflow checks of the translations (dev only: the capture runner's {@code language
 * cuts} turns it on). Both text renderers report every string they draw; one that ends in "…" (or "...", which some
 * older screens use) without being a whole text of the language files was cut to fit its box.
 */
public final class CutText {
    /** Off in play: then {@link #drawn} returns at once. */
    public static volatile boolean watching;
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    private CutText() {
    }

    /** A renderer drew {@code text}. */
    public static void drawn(String text) {
        if (!watching || !(text.endsWith("…") || text.endsWith("...")) || JelloText.isWholeText(text)) {
            return;
        }
        SEEN.add(text);
    }

    /** The cut texts drawn since the last call, sorted; forgets them. */
    public static List<String> take() {
        List<String> cut = new ArrayList<>(new TreeSet<>(SEEN));
        SEEN.removeAll(cut);
        return cut;
    }
}
