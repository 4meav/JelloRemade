package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What board mb02 draws that Jello AI's kit doesn't have: 36 px buttons, chips with a lock, its darker red, and the key,
 * copy and file icons.
 */
final class BuildKit {
    /** The boards' red for words. */
    static final int DANGER_INK = 0xFFC23A33;
    static final float BUTTON_H = 36.0F;
    private static final float ICON_W = 24.0F;

    /** An icon in a 16 px box at (x, y). */
    @FunctionalInterface
    interface Glyph {
        void draw(Ui6Canvas c, float x, float y, int color);
    }

    /** What a chip starts with. */
    enum Lead {
        NONE, DOT, LOCK
    }

    private BuildKit() {
    }

    // ---- Buttons -----------------------------------------------------------------------------------------------

    private static float pad(AiKit.Btn kind) {
        return kind == AiKit.Btn.GHOST ? 10.0F : 16.0F;
    }

    static float buttonWidth(Ui6Context ui, AiKit.Btn kind, String label, @Nullable Glyph icon) {
        return 2.0F * pad(kind) + (icon != null ? ICON_W : 0.0F) + ui.textWidth(AiLook.ui(), label, 14.0F);
    }

    /** A 36 px button: {@code PRI}, {@code SEC} or {@code GHOST}; true on the frame it is clicked. */
    static boolean button(Ui6Context ui, Object id, float x, float y, AiKit.Btn kind, String label, @Nullable Glyph icon,
                          boolean live) {
        float w = buttonWidth(ui, kind, label, icon);
        Ui6Input.State st = live ? ui.input.widget(id, x, y, w, BUTTON_H, true) : null;
        boolean hovered = st != null && st.hovered();
        float hover = st != null && st.pressed() ? 1.4F : ui.anim.value01(id, 0, hovered ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }
        Ui6Canvas c = ui.canvas();
        float r = BUTTON_H * 0.5F;
        int rest = Ui6Color.darken(AiLook.field(), 0.035F);
        int fill = switch (kind) {
            case PRI -> Ui6Color.lerp(AiLook.accent(), Ui6Color.darken(AiLook.accent(), 0.08F), Math.min(1.0F, hover));
            case GHOST -> Ui6Color.withAlpha(AiLook.accent(), 0.10F * hover);
            default -> Ui6Color.lerp(rest, Ui6Color.darken(rest, 0.06F), Math.min(1.0F, hover));
        };
        int ink = switch (kind) {
            case PRI -> 0xFFFFFFFF;
            case GHOST -> AiLook.accent();
            default -> AiLook.ink();
        };
        if (kind == AiKit.Btn.PRI) {
            c.shadow(x, y, w, BUTTON_H, r, AiLook.accentGlow());
        }
        if (Ui6Color.alpha(fill) > 0) {
            c.roundRect(x, y, w, BUTTON_H, r, fill);
        }
        float at = x + pad(kind);
        if (icon != null) {
            icon.draw(c, at, y + (BUTTON_H - 16.0F) * 0.5F, ink);
            at += ICON_W;
        }
        ui.textMiddle(AiLook.ui(), label, at, y + r, 14.0F, ink);
        if (st != null && st.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, w + 6.0F, BUTTON_H + 6.0F, r + 3.0F, 0, 2.0F, AiLook.accent(0.5F));
        }
        return st != null && st.clicked();
    }

    /** Buttons left to right, 10 px apart. */
    static final class Row {
        private final Ui6Context ui;
        private final boolean live;
        private final float y;
        private float x;

        Row(Ui6Context ui, float x, float y, boolean live) {
            this.ui = ui;
            this.x = x;
            this.y = y;
            this.live = live;
        }

        boolean button(Object id, AiKit.Btn kind, String label) {
            boolean clicked = BuildKit.button(this.ui, id, this.x, this.y, kind, label, null, this.live);
            this.x += buttonWidth(this.ui, kind, label, null) + 10.0F;
            return clicked;
        }
    }

    // ---- Chips -------------------------------------------------------------------------------------------------

    static float chipWidth(Ui6Context ui, String text, Lead lead) {
        return 22.0F + ui.textWidth(AiLook.ui(), text, 13.0F) + switch (lead) {
            case NONE -> 0.0F;
            case DOT -> 13.0F;
            case LOCK -> 17.0F;
        };
    }

    /** A 26 px chip; {@link AiKit.Chip#BAD} in the boards' darker red. */
    static void chip(Ui6Context ui, String text, AiKit.Chip kind, Lead lead, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, chipWidth(ui, text, lead), 26.0F, 13.0F, switch (kind) {
            case AC -> AiLook.accentSoft();
            case OK -> AiLook.successSoft();
            case WA -> AiLook.warnSoft();
            case BAD -> AiLook.dangerSoft();
            case SOLID -> AiLook.accent();
            case NEU -> AiLook.field();
        });
        int ink = chipInk(kind);
        float at = x + 11.0F;
        if (lead == Lead.DOT) {
            c.circle(at + 3.5F, y + 13.0F, 3.5F, ink);
            at += 13.0F;
        } else if (lead == Lead.LOCK) {
            AiIcon.LOCK.draw(c, at, y + 7.0F, 12.0F, ink);
            at += 17.0F;
        }
        ui.textMiddle(AiLook.ui(), text, at, y + 13.0F, 13.0F, ink);
    }

    static int chipInk(AiKit.Chip kind) {
        return switch (kind) {
            case AC -> AiLook.accent();
            case OK -> AiLook.successInk();
            case WA -> AiLook.warnInk();
            case BAD -> DANGER_INK;
            case SOLID -> 0xFFFFFFFF;
            case NEU -> AiLook.muted();
        };
    }

    // ---- Icons and marks ---------------------------------------------------------------------------------------

    /** A sheet of paper, 10 x 14, its corner cut. */
    static void fileIcon(Ui6Canvas c, float x, float y) {
        c.polyline(new float[]{x, y, x + 7, y, x + 10, y + 3, x + 10, y + 14, x, y + 14, x, y}, 1.5F, 0.0F, 0.0F, AiLook.faint());
    }

    /** Two sheets, one over the other: the Copy button's. */
    static void copyIcon(Ui6Canvas c, float x, float y, int color) {
        c.roundRect(x + 5.0F, y + 5.0F, 9.5F, 9.5F, 2.4F, 0, 1.6F, color);
        c.polyline(new float[]{x + 3, y + 10.2F, x + 1.6F, y + 9.4F, x + 1.6F, y + 2.8F, x + 2.8F, y + 1.6F, x + 9.4F, y + 1.6F,
                x + 10.2F, y + 3}, 1.6F, 0.0F, 0.0F, color);
    }

    /** A key lying down, 16 px. */
    static void keyIcon(Ui6Canvas c, float x, float y, int color) {
        c.ring(x + 4.6F, y + 8.0F, 3.6F, 1.7F, color);
        c.polyline(new float[]{x + 8.2F, y + 8, x + 15, y + 8, x + 15, y + 11}, 1.7F, 0.0F, 0.0F, color);
        c.line(x + 11.8F, y + 8.0F, x + 11.8F, y + 10.6F, 1.7F, color);
    }

    /** A step's or a block's round mark, {@code r} from its middle: a green tick. */
    static void tick(Ui6Canvas c, float cx, float cy, float r) {
        c.circle(cx, cy, r, AiLook.success());
        BuildStage.checkMark(c, cx, cy, r * 1.1F, 0xFFFFFFFF);
    }

    /** An amber "!": a part that isn't possible yet. */
    static void bang(Ui6Canvas c, float cx, float cy, float r) {
        float u = r / 11.0F;
        c.circle(cx, cy, r, AiLook.warning());
        c.roundRect(cx - u, cy - 6.0F * u, 2.0F * u, 8.0F * u, u, 0xFFFFFFFF);
        c.circle(cx, cy + 5.0F * u, 1.3F * u, 0xFFFFFFFF);
    }

    /** A red lock: this server's rules ban it. */
    static void lock(Ui6Canvas c, float cx, float cy, float r) {
        c.circle(cx, cy, r, AiLook.danger());
        AiIcon.LOCK.drawCentered(c, cx, cy, r * 1.2F, 0xFFFFFFFF);
    }

    /** A red cross: it failed. */
    static void cross(Ui6Canvas c, float cx, float cy, float r) {
        float u = r / 11.0F;
        c.circle(cx, cy, r, AiLook.danger());
        c.line(cx - 3.5F * u, cy - 3.5F * u, cx + 3.5F * u, cy + 3.5F * u, 1.8F * u, 0xFFFFFFFF);
        c.line(cx + 3.5F * u, cy - 3.5F * u, cx - 3.5F * u, cy + 3.5F * u, 1.8F * u, 0xFFFFFFFF);
    }

    // ---- Words -------------------------------------------------------------------------------------------------

    /**
     * "about 0.6 ¢", "free" when it cost nothing (Ollama), "cost unknown" without prices: Tell Jello's money words, for
     * what this build cost, whatever model is picked by now.
     */
    static String money(BuildView v) {
        if (v.spentKnown && v.spent == 0.0) {
            return JelloText.t("ai.tell.cost.free", "free");
        }
        return v.spentKnown ? JelloText.t("ai.tell.cost.about", "about {0}", TellLines.money(v.spent))
                : JelloText.t("ai.tell.cost.unknown", "cost unknown");
    }

    /**
     * Where links {@code widths} wide go after words that end at {@code from}, {@code gap} (its " · ") between two on a
     * line, none past {@code room}: each one's x and how many lines below the words it is.
     */
    static List<float[]> flow(float from, float[] widths, float gap, float room) {
        List<float[]> out = new ArrayList<>();
        float at = from;
        int row = 0;
        for (int i = 0; i < widths.length; i++) {
            float x = at + (i > 0 ? gap : 0.0F);
            if (x + widths[i] > room && at > 0.0F) {
                x = 0.0F;
                row++;
            }
            out.add(new float[]{x, row});
            at = x + widths[i];
        }
        return out;
    }

    /** {@code text} without the full stops at its end. */
    static String trimStop(String text) {
        String t = text.strip();
        while (t.endsWith(".")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }
}
