package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.build.BuildAsk;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.i18n.JelloText;

import java.util.ArrayList;
import java.util.List;

/**
 * Tell Jello in the Spotlight (board t06): with Tell Jello ready and two words or more typed, the Jello AI section ends
 * with "Tell Jello: “…”"; choosing it opens the Hub and sends the words there. Off, without a key or outside a world,
 * there is no row. Words asking for a module ("make a module that…") get "Build a module: “…”" instead, and typing
 * "Build a module" or "New module" offers Build a module itself (board mb01).
 */
public final class TellSpotlight {
    private static final int ACCENT = 0xFF3D99F6;

    private TellSpotlight() {
    }

    /** Jello AI's rows for {@code typed}, with the Tell Jello row after them when it applies. */
    public static List<PaletteItem> withTell(List<PaletteItem> jelloAi, String typed) {
        String words = typed.strip().replaceAll("\\s+", " ");
        // Outside a world (and in tests) Jello AI isn't running: no row, and Tell Jello isn't even loaded.
        if (!JelloAi.get().available()) {
            return jelloAi;
        }
        boolean ask = BuildAsk.isRequest(words);
        if (ask || BuildAsk.namesBuilder(words)) {
            jelloAi = new ArrayList<>(jelloAi);
            jelloAi.add(builder(ask ? words : null, words));
            if (ask) {
                return jelloAi;
            }
        }
        if (words.indexOf(' ') < 0) {
            return jelloAi;
        }

        TellJello tell = TellJello.get();
        if (TellLines.state(tell) != null || tell.sending()) {
            return jelloAi;
        }

        List<PaletteItem> out = new ArrayList<>(jelloAi);
        PaletteItem item = PaletteIndex.action("ai:tell", JelloText.t("ai.tell.spot", "Tell Jello: “{0}”", words), "",
                UxIcons.GO, () -> TellBox.get().sendFromSpotlight(words));
        item.art = new PaletteItem.Art.Tile(ACCENT, UxIcons.GO);
        String right = JelloText.t("ai.tell.spot.right", "{0} · Enter", tell.modelName());
        item.right = () -> right;
        out.add(item);
        return out;
    }

    /** "Build a module" (or "New module" while that is typed), or "Build a module: “…”" sending {@code send}. */
    private static PaletteItem builder(@org.jspecify.annotations.Nullable String send, String typed) {
        String title;
        if (send != null) {
            title = JelloText.t("ai.build.spot.ask", "Build a module: “{0}”", send);
        } else if (typed.toLowerCase(java.util.Locale.ROOT).startsWith("new")) {
            title = JelloText.t("ai.build.spot.new", "New module");
        } else {
            title = JelloText.t("ai.build.title", "Build a module");
        }
        PaletteItem item = PaletteIndex.action(send != null ? "ai:build-ask" : "ai:build", title,
                JelloText.t("ai.build.spot.sub", "Jello AI writes it, checks it and tests it"), UxIcons.PLUS,
                () -> BuildScreen.open(send));
        item.art = new PaletteItem.Art.Tile(ACCENT, UxIcons.PLUS);
        String right = JelloText.t("ai.build.spot.right", "Jello AI · Enter");
        item.right = () -> right;
        return item;
    }
}
