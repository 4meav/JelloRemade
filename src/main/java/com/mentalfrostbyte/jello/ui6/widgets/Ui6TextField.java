package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/**
 * A one-line text field: caret, selection by mouse and keyboard, word jumps, clipboard, sideways scrolling. Committed IME
 * text arrives like typing; there is no inline composition preview.
 */
public final class Ui6TextField {
    private Ui6TextField() {
    }

    /** @return true when the text changed this frame; see also {@link Ui6TextModel#submitted()} */
    public static boolean draw(Ui6Context ui, Object id, Ui6TextModel model, float x, float y, float w, float h,
                               String placeholder, @Nullable Ui6Icon icon) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.IBEAM);
        }

        boolean focused = state.focused();
        if (focused) {
            ui.input.captureText(id);
        }

        Ui6Canvas c = ui.canvas();
        Ui6Palette p = ui.palette();
        Ui6Font font = Ui6Context.regular();
        float size = Ui6Tokens.type(h >= 36.0F ? "body" : "field").size();
        float textX = x + (icon == null ? 12.0F : 32.0F);
        float textW = Math.max(8.0F, x + w - 12.0F - textX);
        String before = model.text;
        edit(ui, id, model, state, font, size, textX);

        float radius = Math.min(Ui6Tokens.radius("field"), h * 0.5F);
        float focus = ui.anim.value01(id, 1, focused ? 1.0F : 0.0F, Ui6Context.slide());
        c.roundRect(x, y, w, h, radius, Ui6Color.lerp(p.field(), p.surface(), focus), focus > 0.01F ? Ui6Tokens.size("fieldBorder") : 0.0F,
                Ui6Color.withAlpha(Ui6Theme.accent(), focus));
        float cy = y + h * 0.5F;
        if (icon != null) {
            icon.draw(c, x + 18.0F, cy, 13.0F, p.faint());
        }

        float caretX = c.textWidth(font, model.text.substring(0, Math.min(model.caret, model.text.length())), size);
        float full = c.textWidth(font, model.text, size);
        scroll(model, focused, caretX, full, textW);

        float line = c.lineHeight(font, size);
        float top = cy - line * 0.5F;
        c.push();
        c.clip(textX - 1.0F, y, textW + 2.0F, h);
        if (focused && model.caret != model.anchor) {
            float a = c.textWidth(font, model.text.substring(0, Math.min(model.caret, model.anchor)), size);
            float b = c.textWidth(font, model.text.substring(0, Math.max(model.caret, model.anchor)), size);
            c.rect(textX + a - model.scroll, top, b - a, line, Ui6Color.withAlpha(Ui6Theme.accent(), 0.28F));
        }

        if (model.text.isEmpty()) {
            c.text(font, placeholder, textX, top, size, p.faint());
        } else {
            c.text(font, model.text, textX - model.scroll, top, size, p.ink());
        }

        boolean blink = ui.millis() - model.lastEdit < 500L || (ui.millis() / 530L) % 2L == 0L;
        if (focused && blink) {
            c.rect(textX + caretX - model.scroll, top + 1.0F, 1.25F, line - 2.0F, p.ink());
        }

        c.pop();
        if (model.keyHint != null && model.text.isEmpty() && !focused) {
            Ui6Widgets.keycap(ui, model.keyHint, x + w - 28.0F, cy);
        }

        return !before.equals(model.text);
    }

    /**
     * How a {@link #bare} field looks: it has no box of its own, for a search bar that draws its body itself. The text's
     * line box is centred in the field's height; the caret is bright for the second half of every second and faint for the
     * first, as in the Jello 5 field.
     */
    public record Bare(Ui6Font font, float size, int ink, int placeholderInk, int caret, int selection) {
    }

    /**
     * The input half of a {@link #bare} field, for a screen that lays its results out from the new text before it draws:
     * registers the box and applies this frame's typing. Call it once a frame, then {@link #bareDraw} with the same box.
     *
     * @return true when the text changed this frame
     */
    public static boolean bareInput(Ui6Context ui, Object id, Ui6TextModel model, float x, float y, float w, float h, Bare look) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.IBEAM);
        }

        if (state.focused()) {
            ui.input.captureText(id);
        }

        String before = model.text;
        edit(ui, id, model, state, look.font(), look.size(), x);
        return !before.equals(model.text);
    }

    /** The drawing half of a {@link #bare} field. */
    public static void bareDraw(Ui6Context ui, Object id, Ui6TextModel model, float x, float y, float w, float h,
                                String placeholder, Bare look) {
        boolean focused = id.equals(ui.input.focus());
        Ui6Canvas c = ui.canvas();
        float textW = Math.max(8.0F, w - 4.0F);
        float caretX = c.textWidth(look.font(), model.text.substring(0, Math.min(model.caret, model.text.length())), look.size());
        scroll(model, focused, caretX, c.textWidth(look.font(), model.text, look.size()), textW);

        float line = c.lineHeight(look.font(), look.size());
        float top = y + (h - line) * 0.5F;
        c.push();
        c.clip(x - 1.0F, y, textW + 2.0F, h);
        if (focused && model.caret != model.anchor) {
            float a = c.textWidth(look.font(), model.text.substring(0, Math.min(model.caret, model.anchor)), look.size());
            float b = c.textWidth(look.font(), model.text.substring(0, Math.max(model.caret, model.anchor)), look.size());
            c.rect(x + a - model.scroll, top, b - a, line, look.selection());
        }

        if (focused) {
            boolean bright = ui.millis() % 1000L >= 500L;
            int caret = Ui6Color.withAlpha(look.caret(), bright ? 0.8F : 0.1F);
            float at = x + caretX - model.scroll;
            c.rect(model.text.isEmpty() ? at : at - 1.0F, top + 2.0F, 1.0F, line - 3.0F, caret);
        }

        if (model.text.isEmpty()) {
            c.text(look.font(), placeholder, x, top, look.size(), look.placeholderInk());
        } else {
            c.text(look.font(), model.text, x - model.scroll, top, look.size(), look.ink());
        }

        c.pop();
    }

    private static void scroll(Ui6TextModel model, boolean focused, float caretX, float full, float textW) {
        if (!focused) {
            model.scroll = 0.0F;
        } else if (caretX - model.scroll > textW - 2.0F) {
            model.scroll = caretX - textW + 2.0F;
        } else if (caretX - model.scroll < 0.0F) {
            model.scroll = caretX;
        }

        model.scroll = Math.max(0.0F, Math.min(model.scroll, Math.max(0.0F, full - textW + 2.0F)));
    }

    /** Applies this frame's pointer, typed text and keys to the model. */
    private static void edit(Ui6Context ui, Object id, Ui6TextModel model, Ui6Input.State state, Ui6Font font, float size,
                             float textX) {
        Ui6Canvas c = ui.canvas();
        model.submitted = false;

        if (state.pressedNow() || state.held()) {
            ui.input.ownDrag(id);
            int at = indexAt(c, font, size, model.text, ui.input.pointerX() - textX + model.scroll);
            model.caret = at;
            if (state.pressedNow()) {
                model.anchor = at;
            }

            model.lastEdit = ui.millis();
        }

        if (state.doubleClicked()) {
            model.selectAll();
        }

        String typed = ui.input.typed(id);
        if (!typed.isEmpty()) {
            model.insert(typed);
            model.lastEdit = ui.millis();
        }

        for (KeyEvent key : ui.input.keys(id)) {
            press(model, key);
            model.lastEdit = ui.millis();
        }
    }

    private static int indexAt(Ui6Canvas c, Ui6Font font, float size, String text, float at) {
        float previous = 0.0F;
        int i = 0;
        while (i < text.length()) {
            int next = text.offsetByCodePoints(i, 1);
            float width = c.textWidth(font, text.substring(0, next), size);
            if (at < (previous + width) * 0.5F) {
                return i;
            }

            previous = width;
            i = next;
        }

        return text.length();
    }

    private static void press(Ui6TextModel m, KeyEvent key) {
        boolean shift = key.hasShiftDown();
        boolean word = key.hasControlDown();
        if (key.isSelectAll()) {
            m.selectAll();
        } else if (key.isCopy() || key.isCut()) {
            if (m.caret != m.anchor) {
                Minecraft.getInstance().keyboardHandler.setClipboard(m.selectedText());
                if (key.isCut()) {
                    m.insert("");
                }
            }
        } else if (key.isPaste()) {
            m.insert(Minecraft.getInstance().keyboardHandler.getClipboard());
        } else if (key.key() == InputConstants.KEY_BACKSPACE || key.key() == InputConstants.KEY_DELETE) {
            if (m.caret == m.anchor) {
                m.anchor = m.step(m.caret, key.key() == InputConstants.KEY_DELETE, word);
            }

            m.insert("");
        } else if (key.isLeft() || key.isRight()) {
            if (!shift && m.caret != m.anchor) {
                m.caret = key.isLeft() ? Math.min(m.caret, m.anchor) : Math.max(m.caret, m.anchor);
            } else {
                m.caret = m.step(m.caret, key.isRight(), word);
            }

            if (!shift) {
                m.anchor = m.caret;
            }
        } else if (key.key() == InputConstants.KEY_HOME || key.key() == InputConstants.KEY_END || key.isUp() || key.isDown()) {
            m.caret = key.key() == InputConstants.KEY_HOME || key.isUp() ? 0 : m.text.length();
            if (!shift) {
                m.anchor = m.caret;
            }
        } else if (key.isConfirmation()) {
            m.submitted = true;
        }
    }
}
