package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.keys.AiKeys;

import java.util.function.Supplier;

/**
 * The names of the Jello AI keys as the player has bound them, for footers and hints ("H", "Alt N"); the defaults where
 * the binds cannot be read (unit tests).
 */
public final class AiKeysText {
    private AiKeysText() {
    }

    public static String hub() {
        return read(() -> AiKeys.HUB.text(), "J");
    }

    public static String go() {
        return read(() -> AiKeys.GO.text(), "H");
    }

    public static String mine() {
        return read(() -> AiKeys.MINE.text(), "Alt H");
    }

    public static String pause() {
        return read(() -> AiKeys.PAUSE.text(), "N");
    }

    public static String stop() {
        return read(() -> AiKeys.STOP.text(), "Alt N");
    }

    /** "Show the path in the world"; empty when not bound. */
    public static String path() {
        return read(() -> AiKeys.PATH.text(), "");
    }

    /** "Next job"; empty when not bound. */
    public static String next() {
        return read(() -> AiKeys.NEXT.text(), "");
    }

    public static String spotlight() {
        return "`";
    }

    private static String read(Supplier<String> key, String fallback) {
        try {
            return key.get();
        } catch (RuntimeException | LinkageError e) {
            return fallback;
        }
    }
}
