package com.mentalfrostbyte.jello.gui.impl.jello.ai;

/**
 * The names of the Jello AI keys as the player has bound them, for footers and hints ("H", "Alt N").
 */
public final class AiKeysText {
    private AiKeysText() {
    }

    public static String hub() {
        return "Y";
    }

    public static String go() {
        return "H";
    }

    public static String mine() {
        return "Alt H";
    }

    public static String pause() {
        return "N";
    }

    public static String stop() {
        return "Alt N";
    }

    /** "Show the path in the world"; empty when not bound. */
    public static String path() {
        return "";
    }

    /** "Next job"; empty when not bound. */
    public static String next() {
        return "";
    }

    public static String spotlight() {
        return "`";
    }
}
