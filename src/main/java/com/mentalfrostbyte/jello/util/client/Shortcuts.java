package com.mentalfrostbyte.jello.util.client;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.Locale;

/**
 * The shortcut key: Command (⌘) on a Mac, Ctrl elsewhere. It is the key that goes with C, V, A, X and Z, and with a
 * click to pick more than one thing.
 */
public final class Shortcuts {
    /** True on macOS. */
    public static final boolean MAC = isMac(System.getProperty("os.name", ""));

    private Shortcuts() {
    }

    static boolean isMac(String osName) {
        String os = osName.toLowerCase(Locale.ROOT);
        return os.startsWith("mac") || os.startsWith("darwin");
    }

    /** True while the shortcut key is held: either Command key on a Mac, either Ctrl key elsewhere. */
    public static boolean down() {
        return MAC
                ? InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI)
                : InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    /** How a shortcut is written: "⌘F" on a Mac, "Ctrl+F" elsewhere. */
    public static String label(String key) {
        return label(MAC, key);
    }

    static String label(boolean mac, String key) {
        return mac ? "⌘" + key : "Ctrl+" + key;
    }
}
