package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;

/** Small pieces Tell Jello's screens share: where the board is, the rows of Settings, links, radios, the buttons' jobs. */
final class TellUi {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Tell");
    /** Where "Get a key ›" goes: the Claude Console's API keys page. Opened only on a click. */
    static final String GET_KEY_URL = "https://console.anthropic.com/settings/keys";
    /** Anthropic's terms and privacy policy for the API. Opened only on a click. */
    static final String TERMS_URL = "https://www.anthropic.com/legal/commercial-terms";

    private TellUi() {
    }

    /** The 1920 x 1080 board's left edge, as {@link com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen} places it. */
    static float ox(Ui6Context ui) {
        return Math.round((ui.width() - AiKit.BOARD_W) * 0.5F);
    }

    static float oy(Ui6Context ui) {
        return Math.round((ui.height() - AiKit.BOARD_H) * 0.5F);
    }

    /** What a line's or the box's button does. */
    static void act(TellLines.Action action) {
        switch (action) {
            case TURN_ON, SET_UP -> TellFirstUse.open();
            case SETTINGS -> TellSettingsPage.open();
            case RAISE_CAP -> TellCapMenu.open();
            case TRY_AGAIN -> TellBox.get().again();
            case NONE -> {
            }
        }
    }

    /** A Settings row's words: the title (16 px) and the smaller words under it. */
    static void row(Ui6Context ui, float x, float y, float w, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        if (!sub.isEmpty()) {
            AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), w);
        }
    }

    /** A row with a switch at its right end; returns the switch's new value. */
    static boolean toggleRow(Ui6Context ui, Object id, float x, float y, float w, String title, String sub, boolean on) {
        row(ui, x, y, w - 70.0F, title, sub);
        return AiKit.toggle(ui, id, x + w - 46.0F, y + 8.5F, on, true);
    }

    /** Accent words that act like a link; true on the frame they are clicked. */
    static boolean link(Ui6Context ui, Object id, String text, float x, float top, float size) {
        float w = ui.textWidth(AiLook.ui(), text, size);
        Ui6Input.State st = ui.input.widget(id, x, top - 2.0F, w, size + 6.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        AiKit.text(ui, AiLook.ui(), text, x, top, size, st.hovered() ? AiLook.accent(0.8F) : AiLook.accent());
        return st.clicked();
    }

    /** A round choice, 18 px: a thick accent ring when on, a thin grey one when off. */
    static void radio(Ui6Canvas c, float x, float y, boolean on) {
        if (on) {
            c.ring(x + 9.0F, y + 9.0F, 9.0F, 5.0F, AiLook.accent());
        } else {
            c.ring(x + 9.0F, y + 9.0F, 9.0F, 1.5F, AiLook.faint());
        }
    }

    /** A drop-down's closed face: the choice and a chevron, {@code w} wide and 38 high; true when clicked. */
    static boolean dropdown(Ui6Context ui, Object id, float x, float y, float w, String text) {
        Ui6Input.State st = ui.input.widget(id, x, y, w, 38.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        if (AiLook.six()) {
            c.roundRect(x, y, w, 38.0F, AiLook.rField(), AiLook.field());
        } else {
            c.rect(x, y + 37.0F, w, 1.0F, 0x47000000);
        }

        ui.textMiddle(AiLook.ui(), text, x + 12.0F, y + 19.0F, 15.0F, AiLook.ink());
        float cx = x + w - 20.0F;
        c.polyline(new float[]{cx - 4.5F, y + 17.0F, cx, y + 21.5F, cx + 4.5F, y + 17.0F}, 1.6F, 0.0F, 0.0F, AiLook.faint());
        return st.clicked();
    }

    /** Opens {@code url} in the browser (only ever on a click). */
    static void open(String url) {
        try {
            Blaze3D.openUri(URI.create(url));
        } catch (RuntimeException e) {
            LOG.warn("Couldn't open {}: {}", url, e.getClass().getSimpleName());
        }
    }
}
