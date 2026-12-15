package com.mentalfrostbyte.jello.ui6;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import org.jspecify.annotations.Nullable;

/**
 * Which Jello UI is on, and the glass UI 6 draws with. <b>UI 5</b> (the default) is the Jello port as it has always been;
 * <b>UI 6</b> swaps in the UI 6 HUD and the Jello 6 screens. Both choices are read live from {@code sigma5/config.json}
 * (under {@code "jello6"}), so switching takes effect on the next frame.
 *
 * <p>Feature code gates its UI 6 entry points on {@link #isUi6()}.
 */
public final class JelloUi {
    private static final String KEY = "jello6";
    private static final String UI6 = "ui6";
    private static final String GLASS_TINTED = "glassTinted";

    private JelloUi() {
    }

    /** True when the player chose Jello UI 6. False (UI 5) until they do. */
    public static boolean isUi6() {
        return flag(UI6);
    }

    /** Chooses UI 6 ({@code true}) or UI 5, saves the choice and drops any {@code F9} HUD override. */
    public static void setUi6(boolean on) {
        store(UI6, on);
        Ui6Hud.clearOverride();
    }

    /** The "Glass Tinted" option: UI 6 glass is tinted with the accent instead of clear. */
    public static boolean isGlassTinted() {
        return flag(GLASS_TINTED);
    }

    public static void setGlassTinted(boolean on) {
        store(GLASS_TINTED, on);
    }

    /** The glass UI 6 surfaces draw with: {@link Ui6Theme#glassTinted()} when the option is on, else the clear glass. */
    public static GlassStyle glass() {
        return isGlassTinted() ? Ui6Theme.glassTinted() : Ui6Theme.glass();
    }

    private static @Nullable JsonObject section() {
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return null;
        }

        JsonElement element = client.config.get(KEY);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static boolean flag(String name) {
        JsonObject section = section();
        if (section == null || !section.has(name)) {
            return false;
        }

        try {
            return section.get(name).getAsBoolean();
        } catch (RuntimeException e) {
            return false; // a hand-edited value of the wrong type
        }
    }

    private static void store(String name, boolean value) {
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return;
        }

        JsonObject section = section();
        if (section == null) {
            section = new JsonObject();
            client.config.add(KEY, section);
        }

        section.addProperty(name, value);
        client.saveClientData();
    }
}
