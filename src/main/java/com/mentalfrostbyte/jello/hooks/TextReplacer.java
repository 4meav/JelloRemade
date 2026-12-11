package com.mentalfrostbyte.jello.hooks;

import com.mentalfrostbyte.jello.event.impl.game.EventReplaceText;
import team.sdhq.eventBus.EventBus;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * E28 {@link EventReplaceText} for the text hook in {@code StringDecomposer}. Every string is drawn and measured
 * several times a frame, so each distinct string is replaced once per frame: the cache empties at the end of every
 * frame, which also picks up setting changes.
 */
public final class TextReplacer {
    private static final int MAX_CACHED = 4096;
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private TextReplacer() {
    }

    public static String replace(String text) {
        if (!EventBus.hasListeners(EventReplaceText.class)) {
            return text;
        }

        String cached = CACHE.get(text);
        if (cached != null) {
            return cached;
        }

        EventReplaceText event = new EventReplaceText(text);
        EventBus.call(event);
        String replaced = event.getText() == null ? text : event.getText();
        if (CACHE.size() >= MAX_CACHED) {
            CACHE.clear();
        }
        CACHE.put(text, replaced);
        return replaced;
    }

    /** From the end of every frame. */
    public static void endFrame() {
        if (!CACHE.isEmpty()) {
            CACHE.clear();
        }
    }
}
