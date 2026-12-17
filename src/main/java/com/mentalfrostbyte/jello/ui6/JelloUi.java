package com.mentalfrostbyte.jello.ui6;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The client's <b>style</b> and the glass it draws with. The UI 6 engine draws the client's UI whatever the style is; the
 * style only picks the look: {@link Style#JELLO5} is the classic Jello 5.1 look, {@link Style#JELLO6} (the default) the look
 * of the Jello 6 mockups. It is read live from {@code sigma5/config.json} (under {@code "jello6"}), and with it the
 * {@link Ui6Tokens} set, so switching takes effect on the next frame.
 */
public final class JelloUi {
    public enum Style {
        JELLO5("jello5", "Jello 5"),
        JELLO6("jello6", "Jello 6");

        private final String id;
        private final String label;

        Style(String id, String label) {
            this.id = id;
            this.label = label;
        }

        /** As saved in the config. */
        public String id() {
            return this.id;
        }

        /** As shown to the player. */
        public String label() {
            return this.label;
        }
    }

    private static final String KEY = "jello6";
    private static final String STYLE = "style";
    private static final String GLASS_TINTED = "glassTinted";
    private static final List<Consumer<Style>> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Style current = Style.JELLO6;
    /** The thread inside {@link #jello5}, or null: style and token reads on it see Jello 5. */
    private static volatile @Nullable Thread pinned;

    private JelloUi() {
    }

    /**
     * Runs {@code draw} in the Jello 5 style whatever style is chosen: the in-game HUD, its editor, the ClickGUI with its
     * music player and the music spectrum keep their Jello 5 look in both Jello modes (user, 2026-12-17). Inside it,
     * {@link #style()}, {@link #isUi6()} and {@link Ui6Tokens} read Jello 5 on this thread only; nothing is saved and no
     * listener is called. Nesting is fine.
     */
    public static void jello5(Runnable draw) {
        Thread thread = Thread.currentThread();
        if (pinned == thread) {
            draw.run();
            return;
        }

        style(); // a style saved meanwhile is taken up (and its listeners run) outside the pin
        pinned = thread;
        Ui6Tokens.pin(thread);
        try {
            draw.run();
        } finally {
            pinned = null;
            Ui6Tokens.pin(null);
        }
    }

    /** True inside {@link #jello5} on this thread. */
    public static boolean isPinned() {
        return pinned == Thread.currentThread();
    }

    /** The active style. Cheap; also notices a config that changed under it and tells the listeners. */
    public static Style style() {
        if (pinned == Thread.currentThread()) {
            return Style.JELLO5;
        }

        Style saved = saved();
        if (saved != current) {
            current = saved;
            Ui6Tokens.use(saved);
            Ui6Theme.styleChanged();
            for (Consumer<Style> listener : LISTENERS) {
                listener.accept(saved);
            }
        }

        return current;
    }

    /** True when the Jello 6 style is active. */
    public static boolean isUi6() {
        return style() == Style.JELLO6;
    }

    /** Switches the style, saves it, and tells the listeners. */
    public static void setStyle(Style style) {
        JsonObject section = writable();
        if (section != null) {
            section.addProperty(STYLE, style.id());
            Client.getInstance().saveClientData();
        }

        style();
    }

    /**
     * Calls {@code listener} on the render thread after the style changed, for anything built from tokens and kept (most
     * code needs no listener: it reads the tokens while drawing).
     */
    public static void addStyleListener(Consumer<Style> listener) {
        LISTENERS.add(listener);
    }

    private static Style saved() {
        JsonObject section = section();
        if (section != null && section.has(STYLE)) {
            try {
                if (Style.JELLO5.id().equals(section.get(STYLE).getAsString())) {
                    return Style.JELLO5;
                }
            } catch (RuntimeException e) {
                return Style.JELLO6; // a hand-edited value of the wrong type
            }
        }

        return Style.JELLO6;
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

    private static @Nullable JsonObject writable() {
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return null;
        }

        JsonObject section = section();
        if (section == null) {
            section = new JsonObject();
            client.config.add(KEY, section);
        }

        return section;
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
        JsonObject section = writable();
        if (section != null) {
            section.addProperty(name, value);
            Client.getInstance().saveClientData();
        }
    }
}
