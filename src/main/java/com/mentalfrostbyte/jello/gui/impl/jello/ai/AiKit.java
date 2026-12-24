package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.i18n.LineBreaks;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The parts every Jello AI screen is made of, drawn the way the approved boards draw them ({@code beta5/ai/gen/common.py}):
 * the blurred world and wordmark, the white title over a glass card, section captions, chips, buttons, the segmented
 * control, switches, round checks, keycaps, bars, tiles and rows. Sizes are board pixels (the screens draw at density 1
 * on a 1920 x 1080 board); colours and radii come from {@link AiLook} so both styles share one layout.
 */
public final class AiKit {
    public static final float BOARD_W = 1920.0F;
    public static final float BOARD_H = 1080.0F;

    /** {@code .btn} kinds. */
    public enum Btn {
        PRI, SEC, DAN, DFILL, WFILL, GHOST,
        /** A grey button with red words ("Allow here", "Start anyway"). */
        SEC_DANGER
    }

    /** {@code .chip} kinds. */
    public enum Chip {
        AC, OK, WA, BAD, NEU, SOLID
    }

    private static final Map<String, ItemStack> STACKS = new HashMap<>();

    private AiKit() {
    }

    /** A sub-id: one part of a widget ({@code id}'s option 2, its knob). */
    public static Object part(Object id, Object part) {
        return new Part(id, part);
    }

    private record Part(Object id, Object part) {
    }

    private static Spring.Params quick() {
        return Ui6Tokens.spring("quick");
    }

    private static Spring.Params snappy() {
        return Ui6Tokens.spring("snappy");
    }

    // ------------------------------------------------------------------------------------------------ screen

    /** True while a page of the Jello Hub draws: the hub's window is its card and its header has the title. */
    private static boolean page;

    /** True while a page of the Jello Hub draws. */
    public static boolean paged() {
        return page;
    }

    /** Draws a screen as a page of the Jello Hub: {@link #title}, {@link #card} and what goes with them draw nothing. */
    static void page(Runnable draw) {
        page = true;
        try {
            draw.run();
        } finally {
            page = false;
        }
    }

    /** The blurred, lightly tinted world and the "Jello" wordmark in the corner. */
    public static void background(Ui6Context ui) {
        ui.dimWorld(0.22F);
        ui.textMiddle(AiLook.light(), "Jello", 17.0F, 42.0F, 46.0F, AiLook.onWorld(0.62F));
    }

    /** {@code .scrtitle}: the screen's white title, its line box's top at {@code top}. */
    public static void title(Ui6Context ui, String text, float x, float top) {
        if (page) {
            return;
        }

        Ui6Canvas c = ui.canvas();
        float center = top + 46.0F * 0.6F;
        float y = center - c.lineHeight(AiLook.medium(), 46.0F) * 0.5F;
        c.textGlow(AiLook.medium(), text, x, y + 2.0F, 46.0F, 0x2E000000, 14.0F, Ui6Canvas.Align.LEFT);
        c.text(AiLook.medium(), text, x, y, 46.0F, 0xFFFFFFFF);
    }

    /** {@code .scrright}: light white text, right-aligned at {@code right}, its line box's top at {@code top}. */
    public static void rightLabel(Ui6Context ui, String text, float right, float top) {
        if (page) {
            return;
        }

        ui.textMiddle(AiLook.light(), text, right, top + 12.0F, 20.0F, AiLook.onWorld(0.78F), Ui6Canvas.Align.RIGHT);
    }

    /** {@code .card}: the glass card a screen sits on. */
    public static void card(Ui6Context ui, float x, float y, float w, float h) {
        if (page) {
            return;
        }

        Ui6Canvas c = ui.canvas();
        float r = AiLook.rCard();
        c.shadow(x, y, w, h, r, AiLook.cardShadow());
        c.glass(x, y, w, h, r, new GlassStyle(0xFFFFFFFF, 0.0F, 1.3F, 0.0F, 0.0F, null, false));
        c.roundRect(x, y, w, h, r, AiLook.cardGlass());
    }

    /** The board's {@code frame()}: title above the card, a right-hand subtitle, the card. */
    public static void frame(Ui6Context ui, String title, @Nullable String right, float x, float y, float w, float h) {
        title(ui, title, x, y - 80.0F);
        if (right != null && !right.isEmpty()) {
            rightLabel(ui, right, x + w, y - 58.0F);
        }

        card(ui, x, y, w, h);
    }

    /** The header's right side on every Jello AI screen: "Engine  Jello AI  · Auto", right-aligned at {@code right}. */
    public static void engineLabel(Ui6Context ui, float right, float top) {
        engineLabel(ui, right, top, null);
    }

    /** With a mode word first: "Jello  ·  Engine  Jello AI  · Auto" (Mine and Area). */
    public static void engineLabel(Ui6Context ui, float right, float top, @Nullable String prefix) {
        if (page) {
            return;
        }

        JelloAi ai = JelloAi.get();
        AiStatus st = ai.status();
        AiSettings.Engine mode = ai.settings().engine();
        String engine = st.active() && !st.engine().isEmpty() ? AiWords.engineName(st.engine())
                : mode == AiSettings.Engine.BARITONE ? "Baritone" : "Jello AI";
        float center = top + 12.0F;
        float at = right;
        if (mode == AiSettings.Engine.AUTO) {
            at -= ui.textMiddle(AiLook.light(), "· " + AiWords.engineMode(mode), at, center, 20.0F,
                    AiLook.onWorld(0.78F * 0.7F), Ui6Canvas.Align.RIGHT) + 12.0F;
        }

        at -= ui.textMiddle(AiLook.medium(), engine, at, center, 20.0F, 0xFFFFFFFF, Ui6Canvas.Align.RIGHT) + 12.0F;
        at -= ui.textMiddle(AiLook.light(), AiWords.t("ai.hub.engine", "Engine"), at, center, 20.0F, AiLook.onWorld(0.78F),
                Ui6Canvas.Align.RIGHT) + 10.0F;
        if (prefix != null) {
            at -= ui.textMiddle(AiLook.light(), "·", at, center, 20.0F, AiLook.onWorld(0.78F * 0.6F), Ui6Canvas.Align.RIGHT) + 10.0F;
            ui.textMiddle(AiLook.light(), prefix, at, center, 20.0F, AiLook.onWorld(0.78F), Ui6Canvas.Align.RIGHT);
        }
    }

    /** A screen frame with the engine label on the right. */
    public static void engineFrame(Ui6Context ui, String title, float x, float y, float w, float h) {
        engineFrame(ui, title, null, x, y, w, h);
    }

    public static void engineFrame(Ui6Context ui, String title, @Nullable String prefix, float x, float y, float w, float h) {
        title(ui, title, x, y - 80.0F);
        engineLabel(ui, x + w, y - 58.0F, prefix);
        card(ui, x, y, w, h);
    }

    /** The row of keys under a screen's card: key, label, key, label... on the world. */
    public static void footerKeys(Ui6Context ui, float x, float y, String... keysAndLabels) {
        if (page) {
            return;
        }

        float at = x;
        for (int i = 0; i + 1 < keysAndLabels.length; i += 2) {
            if (keysAndLabels[i].isEmpty() && keysAndLabels[i + 1].isEmpty()) {
                continue; // a key that isn't there (Tell Jello's, without Tell Jello)
            }

            at += keycap(ui, keysAndLabels[i], at, y) + 8.0F;
            at += ui.textMiddle(AiLook.light(), keysAndLabels[i + 1], at, y + 13.0F, 15.0F, AiLook.onWorld(0.85F)) + 22.0F;
        }
    }

    // ------------------------------------------------------------------------------------------------ type

    /** Text with the top of its CSS line box ({@code line-height: normal}) at {@code top}. */
    public static float text(Ui6Context ui, Ui6Font font, String text, float x, float top, float size, int color) {
        return ui.textMiddle(font, text, x, top + size * 0.6F, size, color);
    }

    public static float text(Ui6Context ui, Ui6Font font, String text, float x, float top, float size, int color,
                             Ui6Canvas.Align align) {
        return ui.textMiddle(font, text, x, top + size * 0.6F, size, color, align);
    }

    /** {@code text} cut with an ellipsis to {@code maxWidth}. */
    public static float textFit(Ui6Context ui, Ui6Font font, String text, float x, float top, float size, int color,
                                float maxWidth) {
        return text(ui, font, ui.canvas().fit(font, text, size, maxWidth), x, top, size, color);
    }

    /** {@code .sect}: the small uppercase caption over a section. */
    public static float sect(Ui6Context ui, String text, float x, float top) {
        boolean six = AiLook.six();
        Ui6Font font = six ? AiLook.medium() : AiLook.light();
        float tracking = 12.0F * (six ? 0.07F : 0.04F);
        String upper = text.toUpperCase(Locale.ROOT);
        float at = x;
        float center = top + 7.2F;
        for (int i = 0; i < upper.length(); ) {
            int cp = upper.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            at += ui.textMiddle(font, ch, at, center, 12.0F, AiLook.faint()) + tracking;
            i += Character.charCount(cp);
        }

        return at - x;
    }

    /** {@code .h1}: 30 px medium. */
    public static float h1(Ui6Context ui, String text, float x, float top) {
        return text(ui, AiLook.medium(), text, x, top, 30.0F, AiLook.ink());
    }

    /** {@code .h2}: the style's title size, medium. */
    public static float h2(Ui6Context ui, String text, float x, float top, Ui6Canvas.Align align) {
        return text(ui, AiLook.medium(), text, x, top, AiLook.h2(), AiLook.ink(), align);
    }

    /** {@code .h3}: 18 px medium. */
    public static float h3(Ui6Context ui, String text, float x, float top) {
        return text(ui, AiLook.medium(), text, x, top, 18.0F, AiLook.ink());
    }

    /**
     * Wrapped text with light runs in {@code color} and {@code **strong**} (ink, medium) and {@code *ink*} (ink) runs, lines
     * {@code lineHeight} apart from {@code top}. Returns the height used.
     */
    public static float para(Ui6Context ui, String text, float x, float top, float w, float size, float lineHeight,
                             int color, Ui6Canvas.Align align, int maxLines) {
        return para(ui, text, x, top, w, size, lineHeight, color, align, maxLines, AiLook.light());
    }

    /** {@link #para} with plain runs in {@code font}. */
    public static float para(Ui6Context ui, String text, float x, float top, float w, float size, float lineHeight,
                             int color, Ui6Canvas.Align align, int maxLines, Ui6Font font) {
        return para(ui, text, x, top, w, size, lineHeight, color, align, maxLines, font, true);
    }

    /** The height {@link #para} would use, without drawing. */
    public static float paraHeight(Ui6Context ui, String text, float w, float size, float lineHeight, int maxLines, Ui6Font font) {
        return para(ui, text, 0.0F, 0.0F, w, size, lineHeight, 0, Ui6Canvas.Align.LEFT, maxLines, font, false);
    }

    private static float para(Ui6Context ui, String text, float x, float top, float w, float size, float lineHeight,
                              int color, Ui6Canvas.Align align, int maxLines, Ui6Font base, boolean draw) {
        Ui6Canvas c = ui.canvas();
        List<Word> words = words(text, color, base);
        float space = c.textWidth(AiLook.light(), " ", size);
        List<List<Word>> lines = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        List<Word> line = new ArrayList<>();
        float lineW = 0.0F;
        for (Word word : words) {
            float ww = 0.0F;
            for (Piece piece : word.pieces()) {
                ww += c.textWidth(piece.font, piece.text, size);
            }

            float add = line.isEmpty() ? ww : (word.joined() ? 0.0F : space) + ww;
            if (!line.isEmpty() && lineW + add > w) {
                lines.add(line);
                widths.add(lineW);
                line = new ArrayList<>();
                lineW = ww;
            } else {
                lineW += add;
            }

            line.add(word);
        }

        if (!line.isEmpty()) {
            lines.add(line);
            widths.add(lineW);
        }

        int count = Math.min(lines.size(), Math.max(1, maxLines));
        for (int i = 0; draw && i < count; i++) {
            float lw = widths.get(i);
            float at = switch (align) {
                case LEFT -> x;
                case CENTER -> x + (w - lw) * 0.5F;
                case RIGHT -> x + w - lw;
            };
            float center = top + lineHeight * (i + 0.5F);
            boolean first = true;
            for (Word word : lines.get(i)) {
                if (!first && !word.joined()) {
                    at += space;
                }

                for (Piece piece : word.pieces()) {
                    at += ui.textMiddle(piece.font, piece.text, at, center, size, piece.color);
                }

                first = false;
            }
        }

        return count * lineHeight;
    }

    /** {@code .body}: 15 px light muted text on 22 px lines. */
    public static float body(Ui6Context ui, String text, float x, float top, float w) {
        return para(ui, text, x, top, w, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 6);
    }

    private record Piece(String text, Ui6Font font, int color) {
    }

    /** A unit a line may break before; {@code joined}: no space before it (CJK text, {@link LineBreaks}). */
    private record Word(List<Piece> pieces, boolean joined) {
    }

    /**
     * Splits marked-up text into words; a word is the pieces between spaces, whatever their style. Chinese and Japanese
     * also break between characters, by {@link LineBreaks#breaksBetween}.
     */
    private static List<Word> words(String text, int color, Ui6Font light) {
        List<Word> words = new ArrayList<>();
        List<Piece> word = new ArrayList<>();
        boolean joined = false;
        char previous = ' ';
        Ui6Font strong = AiLook.medium();
        int ink = AiLook.ink();
        Ui6Font font = light;
        int col = color;
        StringBuilder run = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '*') {
                boolean dbl = text.startsWith("**", i);
                if (!run.isEmpty()) {
                    word.add(new Piece(run.toString(), font, col));
                    run.setLength(0);
                }

                boolean plain = font == light && col == color;
                if (plain) {
                    font = dbl ? strong : light;
                    col = ink;
                } else {
                    font = light;
                    col = color;
                }

                i += dbl ? 2 : 1;
                continue;
            }

            if (Character.isWhitespace(ch)) {
                if (!run.isEmpty()) {
                    word.add(new Piece(run.toString(), font, col));
                    run.setLength(0);
                }

                if (!word.isEmpty()) {
                    words.add(new Word(word, joined));
                    word = new ArrayList<>();
                }
                joined = false;
                previous = ' ';
            } else {
                if (previous != ' ' && LineBreaks.breaksBetween(previous, ch)) {
                    if (!run.isEmpty()) {
                        word.add(new Piece(run.toString(), font, col));
                        run.setLength(0);
                    }

                    if (!word.isEmpty()) {
                        words.add(new Word(word, joined));
                        word = new ArrayList<>();
                    }
                    joined = true;
                }
                run.append(ch);
                previous = ch;
            }

            i++;
        }

        if (!run.isEmpty()) {
            word.add(new Piece(run.toString(), font, col));
        }

        if (!word.isEmpty()) {
            words.add(new Word(word, joined));
        }

        return words;
    }

    // ------------------------------------------------------------------------------------------------ chips

    private static int chipBg(Chip kind) {
        return switch (kind) {
            case AC -> AiLook.accentSoft();
            case OK -> AiLook.successSoft();
            case WA -> AiLook.warnSoft();
            case BAD -> AiLook.dangerSoft();
            case NEU -> AiLook.field();
            case SOLID -> AiLook.accent();
        };
    }

    private static int chipInk(Chip kind) {
        return switch (kind) {
            case AC -> AiLook.accent();
            case OK -> AiLook.successInk();
            case WA -> AiLook.warnInk();
            case BAD -> AiLook.danger();
            case NEU -> AiLook.muted();
            case SOLID -> 0xFFFFFFFF;
        };
    }

    public static float chipWidth(Ui6Context ui, String text, boolean dot, float size) {
        return 22.0F + ui.textWidth(AiLook.ui(), text, size) + (dot ? 13.0F : 0.0F);
    }

    /** A 26 px chip; returns its width. */
    public static float chip(Ui6Context ui, String text, Chip kind, boolean dot, float x, float y) {
        return chip(ui, text, kind, dot, x, y, 26.0F, 13.0F);
    }

    /** The boards' small chip (22 px, 12 px text). */
    public static float chipSmall(Ui6Context ui, String text, Chip kind, boolean dot, float x, float y) {
        return chip(ui, text, kind, dot, x, y, 22.0F, 12.0F);
    }

    public static float chip(Ui6Context ui, String text, Chip kind, boolean dot, float x, float y, float h, float size) {
        Ui6Canvas c = ui.canvas();
        float w = chipWidth(ui, text, dot, size);
        int ink = chipInk(kind);
        c.roundRect(x, y, w, h, h * 0.5F, chipBg(kind));
        float at = x + 11.0F;
        if (dot) {
            c.circle(at + 3.5F, y + h * 0.5F, 3.5F, ink);
            at += 13.0F;
        }

        ui.textMiddle(AiLook.ui(), text, at, y + h * 0.5F, size, ink);
        return w;
    }

    // ------------------------------------------------------------------------------------------------ buttons

    public static float buttonWidth(Ui6Context ui, Btn kind, String label, @Nullable AiIcon icon, boolean sm) {
        return buttonWidth(ui, kind, label, icon, sm, sm ? 14.0F : (kind == Btn.GHOST ? 8.0F : 22.0F));
    }

    public static float buttonWidth(Ui6Context ui, Btn kind, String label, @Nullable AiIcon icon, boolean sm, float pad) {
        if (label.isEmpty() && icon != null) {
            return buttonHeight(sm) + 2.0F; // an icon button (the queue's pause and stop)
        }

        return pad * 2.0F + (icon != null ? 26.0F : 0.0F) + ui.textWidth(AiLook.ui(), label, sm ? 14.0F : 16.0F);
    }

    public static float buttonHeight(boolean sm) {
        return sm ? 32.0F : 42.0F;
    }

    /** {@code .btn}; returns true on the frame it is clicked. */
    public static boolean button(Ui6Context ui, Object id, float x, float y, Btn kind, String label, @Nullable AiIcon icon,
                                 boolean sm, boolean enabled) {
        return button(ui, id, x, y, kind, label, icon, sm, enabled, sm ? 14.0F : (kind == Btn.GHOST ? 8.0F : 22.0F));
    }

    /** A button with its own side padding (the boards' wide "Go"). */
    public static boolean button(Ui6Context ui, Object id, float x, float y, Btn kind, String label, @Nullable AiIcon icon,
                                 boolean sm, boolean enabled, float pad) {
        float h = buttonHeight(sm);
        float size = sm ? 14.0F : 16.0F;
        float w = buttonWidth(ui, kind, label, icon, sm, pad);
        Ui6Canvas c = ui.canvas();
        Ui6Input.State st = enabled ? ui.input.widget(id, x, y, w, h, true) : null;
        boolean hovered = st != null && st.hovered();
        boolean pressed = st != null && st.pressed();
        float hv = ui.anim.value01(id, 0, hovered ? 1.0F : 0.0F, quick());
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        boolean six = AiLook.six();
        int bg;
        int ink;
        switch (kind) {
            case PRI -> {
                bg = pressed ? Ui6Theme.accentPressed() : Ui6Color.lerp(AiLook.accent(), Ui6Theme.accentHover(), hv);
                ink = 0xFFFFFFFF;
            }
            case SEC, SEC_DANGER -> {
                // The real glass card is lighter than the boards' (a bright world shows through), so the Jello 6 fill
                // sits a shade under the field colour to keep the button's edge.
                int rest = AiLook.six() ? Ui6Color.darken(AiLook.field(), 0.035F) : AiLook.field();
                bg = Ui6Color.lerp(rest, Ui6Color.darken(rest, 0.06F), pressed ? 1.0F : hv);
                ink = kind == Btn.SEC_DANGER ? AiLook.danger() : AiLook.ink();
            }
            case DAN -> {
                if (six) {
                    bg = Ui6Color.withAlpha(AiLook.danger(), 0.12F + 0.08F * (pressed ? 1.0F : hv));
                    ink = AiLook.danger();
                } else {
                    bg = Ui6Color.lerp(AiLook.danger(), Ui6Color.darken(AiLook.danger(), 0.12F), pressed ? 1.0F : hv);
                    ink = 0xFFFFFFFF;
                }
            }
            case DFILL -> {
                bg = Ui6Color.lerp(AiLook.danger(), Ui6Color.darken(AiLook.danger(), 0.12F), pressed ? 1.0F : hv);
                ink = 0xFFFFFFFF;
            }
            case WFILL -> {
                bg = Ui6Color.lerp(AiLook.warning(), Ui6Color.darken(AiLook.warning(), 0.12F), pressed ? 1.0F : hv);
                ink = 0xFFFFFFFF;
            }
            default -> {
                bg = Ui6Color.withAlpha(AiLook.accent(), 0.10F * (pressed ? 1.4F : hv));
                ink = AiLook.accent();
            }
        }

        float r = AiLook.rButton(h);
        c.push();
        if (!enabled) {
            c.opacity(!six && kind == Btn.DAN ? 0.3F : 0.42F);
        }

        if (kind == Btn.PRI && six && enabled) {
            c.shadow(x, y, w, h, r, AiLook.accentGlow());
        }

        if (Ui6Color.alpha(bg) > 0) {
            c.roundRect(x, y, w, h, r, bg);
        }

        float at = x + pad;
        if (icon != null && label.isEmpty()) {
            icon.draw(c, x + (w - 18.0F) * 0.5F, y + (h - 18.0F) * 0.5F, 18.0F, ink);
        } else if (icon != null) {
            icon.draw(c, at, y + (h - 18.0F) * 0.5F, 18.0F, ink);
            at += 26.0F;
        }

        ui.textMiddle(AiLook.ui(), label, at, y + h * 0.5F, size, ink);
        if (st != null && st.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, r + 3.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        c.pop();
        return st != null && st.clicked();
    }

    /** Buttons left to right with a gap; {@link #x} is where the next one goes. */
    public static final class Flow {
        public float x;
        public final float y;
        private final float gap;

        public Flow(float x, float y, float gap) {
            this.x = x;
            this.y = y;
            this.gap = gap;
        }

        public boolean button(Ui6Context ui, Object id, Btn kind, String label, @Nullable AiIcon icon) {
            return this.button(ui, id, kind, label, icon, false, true);
        }

        public boolean button(Ui6Context ui, Object id, Btn kind, String label, @Nullable AiIcon icon, boolean sm,
                              boolean enabled) {
            float w = buttonWidth(ui, kind, label, icon, sm);
            // Small buttons sit on the middle of a full-height row.
            float y = sm ? this.y + 5.0F : this.y;
            boolean clicked = AiKit.button(ui, id, this.x, y, kind, label, icon, sm, enabled);
            this.x += w + this.gap;
            return clicked;
        }
    }

    /** A button of {@link #buttons}. */
    public record Button(Object id, Btn kind, String label, @Nullable AiIcon icon, boolean sm, boolean enabled) {
        public Button(Object id, Btn kind, String label, @Nullable AiIcon icon) {
            this(id, kind, label, icon, false, true);
        }

        private boolean closes() {
            return !this.sm && this.kind != Btn.GHOST;
        }
    }

    /**
     * How a row of buttons gets into its width: {@code close} px off each side of a label, {@code bare} without the grey
     * buttons' icons, and {@code two}: the first one on a row of its own, above the others.
     */
    record Fit(float close, boolean bare, boolean two) {
        /** The most a label's sides close up: from 22 px to 17. */
        static final float CLOSE = 5.0F;

        /** {@code total} px of buttons in {@code w}; {@code closing} of them can close up, {@code icons} px can go. */
        static Fit of(float total, int closing, float icons, float w) {
            float over = total - w;
            if (over <= 0.0F) {
                return new Fit(0.0F, false, false);
            }

            float room = closing * 2.0F * CLOSE;
            if (over <= room) {
                return new Fit(over / (closing * 2.0F), false, false);
            }

            if (icons > 0.0F && over - icons <= room) {
                return new Fit(over > icons ? (over - icons) / (closing * 2.0F) : 0.0F, true, false);
            }

            return new Fit(0.0F, false, true);
        }
    }

    /**
     * Buttons left to right that stay inside {@code w} in every language ({@link Fit}); a second row goes above {@code y}.
     * Returns the id of the clicked one, or null.
     */
    public static @Nullable Object buttons(Ui6Context ui, float x, float y, float w, float gap, List<Button> row) {
        float total = gap * (row.size() - 1);
        int closing = 0;
        float icons = 0.0F;
        for (Button b : row) {
            total += buttonWidth(ui, b.kind(), b.label(), b.icon(), b.sm());
            closing += b.closes() ? 1 : 0;
            icons += b.kind() == Btn.SEC && b.icon() != null ? 26.0F : 0.0F;
        }

        Fit fit = Fit.of(total, closing, icons, w);
        if (fit.two() && row.size() > 1) {
            Object above = buttons(ui, x, y - buttonHeight(false) - 10.0F, w, gap, row.subList(0, 1));
            Object below = buttons(ui, x, y, w, gap, row.subList(1, row.size()));
            return above != null ? above : below;
        }

        Object hit = null;
        float at = x;
        for (Button b : row) {
            AiIcon icon = fit.bare() && b.kind() == Btn.SEC ? null : b.icon();
            float pad = b.sm() ? 14.0F : b.kind() == Btn.GHOST ? 8.0F : 22.0F - fit.close();
            // Small buttons sit on the middle of a full-height row.
            if (button(ui, b.id(), at, b.sm() ? y + 5.0F : y, b.kind(), b.label(), icon, b.sm(), b.enabled(), pad)) {
                hit = b.id();
            }

            at += buttonWidth(ui, b.kind(), b.label(), icon, b.sm(), pad) + gap;
        }

        return hit;
    }

    // ------------------------------------------------------------------------------------------------ choice controls

    public static float segWidth(Ui6Context ui, String[] options, float size) {
        float w = 6.0F + 2.0F * (options.length - 1);
        for (String option : options) {
            w += 28.0F + ui.textWidth(AiLook.ui(), option, size);
        }

        return w;
    }

    /** {@code .seg}: returns the option clicked this frame, else {@code on}. */
    public static int seg(Ui6Context ui, Object id, float x, float y, String[] options, int on) {
        return seg(ui, id, x, y, options, on, 14.0F, true);
    }

    public static int seg(Ui6Context ui, Object id, float x, float y, String[] options, int on, float size, boolean enabled) {
        Ui6Canvas c = ui.canvas();
        float h = 36.0F;
        float w = segWidth(ui, options, size);
        c.push();
        if (!enabled) {
            c.opacity(0.45F);
        }

        c.roundRect(x, y, w, h, AiLook.rSeg(h), AiLook.field());
        float[] xs = new float[options.length];
        float[] ws = new float[options.length];
        float at = x + 3.0F;
        for (int i = 0; i < options.length; i++) {
            xs[i] = at;
            ws[i] = 28.0F + ui.textWidth(AiLook.ui(), options[i], size);
            at += ws[i] + 2.0F;
        }

        int result = on;
        if (on >= 0 && on < options.length) {
            float px = ui.anim.value(id, 1, xs[on] - x, snappy()) + x;
            float pw = ui.anim.value(id, 2, ws[on], snappy());
            float pr = AiLook.rSeg(30.0F);
            if (AiLook.six()) {
                c.shadow(px, y + 3.0F, pw, 30.0F, pr, new ShadowStyle(0.0F, 1.0F, 5.0F, 0.0F, 0x21000000));
                c.roundRect(px, y + 3.0F, pw, 30.0F, pr, AiLook.card());
            } else {
                c.roundRect(px, y + 3.0F, pw, 30.0F, pr, AiLook.accent());
            }
        }

        for (int i = 0; i < options.length; i++) {
            boolean sel = i == on;
            Ui6Input.State st = enabled ? ui.input.widget(part(id, i), xs[i], y + 3.0F, ws[i], 30.0F, true) : null;
            if (st != null && st.hovered() && !sel) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            if (st != null && st.clicked()) {
                result = i;
            }

            int ink = sel ? (AiLook.six() ? AiLook.ink() : 0xFFFFFFFF)
                    : (st != null && st.hovered() ? AiLook.ink() : AiLook.muted());
            ui.textMiddle(AiLook.ui(), options[i], xs[i] + 14.0F, y + h * 0.5F, size, ink);
        }

        c.pop();
        return result;
    }

    /** {@code .tog}, 46 x 27; returns the new value (flipped on the frame it is clicked). */
    public static boolean toggle(Ui6Context ui, Object id, float x, float y, boolean on, boolean enabled) {
        return toggle(ui, id, x, y, on, enabled, false);
    }

    /** A toggle drawn at full strength that can't be switched (the lock beside it says why). */
    public static void toggleLocked(Ui6Context ui, Object id, float x, float y, boolean on) {
        toggle(ui, id, x, y, on, false, true);
    }

    private static boolean toggle(Ui6Context ui, Object id, float x, float y, boolean on, boolean enabled, boolean locked) {
        Ui6Canvas c = ui.canvas();
        Ui6Input.State st = enabled ? ui.input.widget(id, x, y, 46.0F, 27.0F, true) : null;
        boolean value = on;
        if (st != null && st.clicked()) {
            value = !on;
        }

        if (st != null && st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float t = ui.anim.value01(id, 1, value ? 1.0F : 0.0F, snappy());
        c.push();
        if (!enabled && !locked) {
            c.opacity(0.45F);
        }

        c.roundRect(x, y, 46.0F, 27.0F, 13.5F, Ui6Color.lerp(AiLook.switchOff(), AiLook.accent(), t));
        float kx = x + 3.0F + 19.0F * t;
        c.shadow(kx, y + 3.0F, 21.0F, 21.0F, 10.5F, new ShadowStyle(0.0F, 1.0F, 4.0F, 0.0F, 0x40000000));
        c.circle(kx + 10.5F, y + 13.5F, 10.5F, 0xFFFFFFFF);
        if (st != null && st.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, 52.0F, 33.0F, 16.5F, 0, 2.0F, AiLook.accent(0.5F));
        }

        c.pop();
        return value;
    }

    /** {@code .chk}: a 22 px round check (no input: the row around it takes the click). */
    public static void check(Ui6Context ui, float x, float y, boolean on) {
        Ui6Canvas c = ui.canvas();
        if (on) {
            c.circle(x + 11.0F, y + 11.0F, 11.0F, AiLook.accent());
            AiIcon.CHECK.drawCentered(c, x + 11.0F, y + 11.0F, 15.0F, 0xFFFFFFFF);
        } else if (AiLook.six()) {
            c.ring(x + 11.0F, y + 11.0F, 11.0F, 2.0F, AiLook.faint());
        } else {
            c.circle(x + 11.0F, y + 11.0F, 11.0F, 0xFFE6E6E6);
        }
    }

    /** A clickable round check with a label after it; returns the new value. */
    public static boolean checkLabel(Ui6Context ui, Object id, float x, float y, String label, float size, boolean on) {
        float w = 22.0F + 10.0F + ui.textWidth(AiLook.ui(), label, size);
        Ui6Input.State st = ui.input.widget(id, x, y, w, 22.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        boolean value = st.clicked() != on;
        check(ui, x, y, value);
        ui.textMiddle(AiLook.ui(), label, x + 32.0F, y + 11.0F, size, AiLook.ink());
        return value;
    }

    /** The boards' stepper: {@code [−] [ n ] [+]}, 150 wide and 32 high. */
    public static final float STEPPER_W = 150.0F;

    /** {@code − n +}: returns the new value, kept in [min, max]; shift-click steps ten times. */
    public static int stepper(Ui6Context ui, Object id, float x, float y, int value, int min, int max, String text) {
        return stepper(ui, id, x, y, value, min, max, 1, text);
    }

    public static int stepper(Ui6Context ui, Object id, float x, float y, int value, int min, int max, int step, String text) {
        Ui6Canvas c = ui.canvas();
        float h = 32.0F;
        int by = Math.max(1, step) * (AiScreen.shift() ? 10 : 1);
        int result = value;
        if (stepButton(ui, part(id, "-"), x, y, "\u2212", value > min)) {
            result = Math.max(min, value - by);
        }

        if (AiLook.six()) {
            c.roundRect(x + 38.0F, y, 74.0F, h, AiLook.rField(), AiLook.field());
        } else {
            c.rect(x + 38.0F, y + h - 1.0F, 74.0F, 1.0F, 0x47000000);
        }

        ui.textMiddle(AiLook.ui(), text, x + 75.0F, y + h * 0.5F, 15.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        if (stepButton(ui, part(id, "+"), x + 118.0F, y, "+", value < max)) {
            result = Math.min(max, value + by);
        }

        return result;
    }

    private static boolean stepButton(Ui6Context ui, Object id, float x, float y, String glyph, boolean enabled) {
        Ui6Input.State st = enabled ? ui.input.widget(id, x, y, 32.0F, 32.0F, true) : null;
        boolean hovered = st != null && st.hovered();
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float hv = ui.anim.value01(id, 0, hovered ? 1.0F : 0.0F, quick());
        int rest = AiLook.six() ? Ui6Color.darken(AiLook.field(), 0.035F) : AiLook.field();
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, 32.0F, 32.0F, AiLook.rButton(32.0F), Ui6Color.lerp(rest, Ui6Color.darken(rest, 0.06F), hv));
        ui.textMiddle(AiLook.ui(), glyph, x + 16.0F, y + 16.0F, 14.0F, enabled ? AiLook.ink() : AiLook.faint(), Ui6Canvas.Align.CENTER);
        return st != null && st.clicked();
    }

    /**
     * {@code .menu}: a list of choices over everything else. Returns the index picked, {@link #MENU_CLOSED} when it was
     * dismissed (a click outside or Escape), or {@link #MENU_OPEN} while it stays up. Draw it last.
     */
    public static int menu(Ui6Context ui, Object id, float x, float y, float w, String[] items, @Nullable String[] subs, int selected) {
        if (ui.input.escaped(part(id, "esc"))) {
            return MENU_CLOSED;
        }

        ui.input.escapable(part(id, "esc"));
        Ui6Input.State outside = ui.input.widget(part(id, "outside"), 0.0F, 0.0F, ui.width(), ui.height(), false);
        float rowH = subs != null ? 48.0F : 38.0F;
        float h = 12.0F + items.length * rowH;
        Ui6Canvas c = ui.canvas();
        float r = AiLook.rMenu();
        c.shadow(x, y, w, h, r, AiLook.menuShadow());
        c.roundRect(x, y, w, h, r, AiLook.card());
        ui.input.block(part(id, "box"), x, y, w, h);
        int picked = MENU_OPEN;
        for (int i = 0; i < items.length; i++) {
            float ry = y + 6.0F + i * rowH;
            Ui6Input.State st = row(ui, part(id, i), x + 6.0F, ry, w - 12.0F, rowH, false, true);
            float tx = x + 18.0F;
            if (i == selected) {
                AiIcon.CHECK.draw(c, x + w - 34.0F, ry + rowH * 0.5F - 8.0F, 16.0F, AiLook.accent());
            }

            if (subs != null) {
                textFit(ui, AiLook.ui(), items[i], tx, ry + 7.0F, 15.0F, AiLook.ink(), w - 70.0F);
                textFit(ui, AiLook.ui(), subs[i], tx, ry + 26.0F, 12.0F, AiLook.muted(), w - 70.0F);
            } else {
                ui.textMiddle(AiLook.ui(), items[i], tx, ry + rowH * 0.5F, 15.0F, AiLook.ink());
            }

            if (st.clicked()) {
                picked = i;
            }
        }

        if (picked == MENU_OPEN && outside.clicked()) {
            return MENU_CLOSED;
        }

        return picked;
    }

    public static final int MENU_OPEN = -1;
    public static final int MENU_CLOSED = -2;

    /** {@code .field}: a text box (grey in Jello 6, an underline in Jello 5); returns true when the text changed. */
    public static boolean field(Ui6Context ui, Object id, Ui6TextModel model, float x, float y, float w, float h,
                                String placeholder, @Nullable AiIcon icon) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        boolean focused = id.equals(ui.input.focus());
        if (six) {
            c.roundRect(x, y, w, h, AiLook.rField(), AiLook.field());
            if (focused) {
                c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, AiLook.rField() + 1.0F, 0, 2.0F, AiLook.accent(0.6F));
            }
        } else {
            c.rect(x, y + h - 1.0F, w, focused ? 2.0F : 1.0F, focused ? AiLook.accent() : 0x47000000);
        }

        float pad = six ? 12.0F : 2.0F;
        float tx = x + pad;
        if (icon != null) {
            icon.draw(c, tx, y + (h - 18.0F) * 0.5F, 18.0F, AiLook.faint());
            tx += 26.0F;
        }

        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 16.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        float tw = x + w - pad - tx;
        boolean changed = Ui6TextField.bareInput(ui, id, model, tx, y, tw, h, look);
        Ui6TextField.bareDraw(ui, id, model, tx, y, tw, h, placeholder, look);
        return changed;
    }

    // ------------------------------------------------------------------------------------------------ small parts

    /** {@code .kc}: a keycap; returns its width. */
    public static float keycap(Ui6Context ui, String text, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = Math.max(26.0F, ui.textWidth(AiLook.medium(), text, 13.0F) + 16.0F);
        float r = AiLook.rKey();
        c.roundRect(x, y, w, 26.0F, r, AiLook.divider());
        c.roundRect(x + 1.0F, y + 1.0F, w - 2.0F, 23.0F, Math.max(0.0F, r - 1.0F), AiLook.card());
        ui.textMiddle(AiLook.medium(), text, x + w * 0.5F, y + 12.5F, 13.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        return w;
    }

    public static float keycapWidth(Ui6Context ui, String text) {
        return Math.max(26.0F, ui.textWidth(AiLook.medium(), text, 13.0F) + 16.0F);
    }

    /** {@code .bar}: a track with {@code frac} filled. */
    public static void bar(Ui6Context ui, float x, float y, float w, float frac, int color) {
        Ui6Canvas c = ui.canvas();
        float h = AiLook.barHeight();
        float r = AiLook.rBar(h);
        c.roundRect(x, y, w, h, r, AiLook.track());
        float f = Math.max(0.0F, Math.min(1.0F, frac));
        if (f > 0.0F) {
            c.roundRect(x, y, Math.max(h, w * f), h, r, color);
        }
    }

    public static void bar(Ui6Context ui, float x, float y, float w, float frac) {
        bar(ui, x, y, w, frac, AiLook.accent());
    }

    /** {@code .tile}. */
    public static void tile(Ui6Context ui, float x, float y, float w, float h) {
        ui.canvas().roundRect(x, y, w, h, AiLook.rTile(), AiLook.tile());
    }

    /** A clickable tile that lifts a little under the pointer. */
    public static Ui6Input.State tileButton(Ui6Context ui, Object id, float x, float y, float w, float h, boolean enabled) {
        Ui6Input.State st = enabled ? ui.input.widget(id, x, y, w, h, true) : null;
        boolean hovered = st != null && st.hovered();
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float hv = ui.anim.value01(id, 0, hovered ? 1.0F : 0.0F, quick());
        Ui6Canvas c = ui.canvas();
        int bg = Ui6Color.lerp(AiLook.tile(), AiLook.six() ? 0xFFEDF1F6 : 0xFFEEEEEE, st != null && st.pressed() ? 1.0F : hv);
        c.roundRect(x, y, w, h, AiLook.rTile(), bg);
        if (st != null && st.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, AiLook.rTile() + 3.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        return st != null ? st : new Ui6Input.State(false, false, false, false, false, false, false, false, false);
    }

    /** {@code .rowi}: a row's hit box and its selected / hover fill. */
    public static Ui6Input.State row(Ui6Context ui, Object id, float x, float y, float w, float h, boolean selected,
                                     boolean clickable) {
        Ui6Input.State st = ui.input.widget(id, x, y, w, h, clickable);
        boolean hovered = clickable && st.hovered();
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float hv = ui.anim.value01(id, 0, hovered ? 1.0F : 0.0F, quick());
        Ui6Canvas c = ui.canvas();
        if (selected) {
            c.roundRect(x, y, w, h, AiLook.rRow(), AiLook.selected());
        } else if (hv > 0.01F) {
            c.roundRect(x, y, w, h, AiLook.rRow(), Ui6Color.withAlpha(AiLook.ink(), 0.045F * hv));
        }

        return st;
    }

    public static void divH(Ui6Context ui, float x, float y, float w) {
        ui.canvas().rect(x, y, w, 1.0F, AiLook.divider());
    }

    public static void divV(Ui6Context ui, float x, float y, float h) {
        ui.canvas().rect(x, y, 1.0F, h, AiLook.divider());
    }

    /** A dashed rounded outline (the empty queue box). */
    public static void dashedBox(Ui6Context ui, float x, float y, float w, float h, float r, float width, int color) {
        List<Float> pts = new ArrayList<>();
        corner(pts, x + w - r, y + r, r, -90.0F);
        corner(pts, x + w - r, y + h - r, r, 0.0F);
        corner(pts, x + r, y + h - r, r, 90.0F);
        corner(pts, x + r, y + r, r, 180.0F);
        pts.add(pts.get(0));
        pts.add(pts.get(1));
        float[] arr = new float[pts.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = pts.get(i);
        }

        ui.canvas().polyline(arr, width, 5.0F, 4.0F, color);
    }

    private static void corner(List<Float> pts, float cx, float cy, float r, float startDeg) {
        for (int i = 0; i <= 6; i++) {
            double a = Math.toRadians(startDeg + 90.0 * i / 6.0);
            pts.add((float) (cx + Math.cos(a) * r));
            pts.add((float) (cy + Math.sin(a) * r));
        }
    }

    // ------------------------------------------------------------------------------------------------ items

    /** The item or block item for a registry id ("minecraft:diamond"); empty when unknown. */
    public static ItemStack stack(@Nullable String id) {
        if (id == null) {
            return ItemStack.EMPTY;
        }

        return STACKS.computeIfAbsent(id, key -> {
            Identifier rl = Identifier.tryParse(key);
            return rl == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(rl));
        });
    }

    public static void item(Ui6Context ui, @Nullable String id, float x, float y, float size) {
        ItemStack stack = stack(id);
        if (!stack.isEmpty()) {
            ui.canvas().item(stack, x, y, size);
        }
    }

    /** The item's name in the game's language ("Diamond"). */
    public static String itemName(@Nullable String id) {
        ItemStack stack = stack(id);
        if (stack.isEmpty()) {
            return id == null ? "" : id.substring(id.indexOf(':') + 1).replace('_', ' ');
        }

        return stack.getHoverName().getString();
    }
}
