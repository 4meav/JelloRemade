package com.mentalfrostbyte.jello.hud.editor;

import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.others.ChatUtil;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

import java.util.function.Consumer;

/**
 * The HUD editor's one-line format field for the Text element. Jello 5 draws the old underlined field, Jello 6 a rounded
 * one; editing is the old field's: everything selected on open, arrows, Home/End, word jumps with Ctrl, clipboard.
 * Keys come from the editor, which keeps Enter and Escape for itself.
 */
final class FormatField {
    private static final int SELECTION = 0xFFABD2FE;
    private static final int UNDERLINE = 0xFFCACACA;
    private static final int INK = 0x010101;

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final String placeholder;
    private final Consumer<String> onChange;
    private String text;
    private int caret;
    /** The other end of the selection; equal to {@link #caret} when nothing is selected. */
    private int anchor;
    /** How far the text is moved left (0 or negative) to keep the caret in view. */
    private float scroll;

    FormatField(int x, int y, int width, int height, String text, String placeholder, Consumer<String> onChange) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.text = text;
        this.placeholder = placeholder;
        this.onChange = onChange;
        this.caret = text.length();
        this.anchor = 0;
    }

    boolean contains(int px, int py) {
        return px >= this.x && py >= this.y && px < this.x + this.width && py < this.y + this.height;
    }

    void type(String typed) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < typed.length(); i++) {
            if (ChatUtil.method32486(typed.charAt(i))) {
                clean.append(typed.charAt(i));
            }
        }
        if (!clean.isEmpty()) {
            this.replace(this.from(), this.to(), clean.toString());
        }
    }

    void key(int key, KeyEvent event) {
        boolean shift = event.hasShiftDown();
        boolean word = event.hasControlDown();
        if (event.isSelectAll()) {
            this.caret = this.text.length();
            this.anchor = 0;
        } else if (event.isCopy() || event.isCut()) {
            if (this.caret != this.anchor) {
                Minecraft.getInstance().keyboardHandler.setClipboard(this.text.substring(this.from(), this.to()));
                if (event.isCut()) {
                    this.replace(this.from(), this.to(), "");
                }
            }
        } else if (event.isPaste()) {
            this.type(Minecraft.getInstance().keyboardHandler.getClipboard());
        } else if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (this.caret != this.anchor) {
                this.replace(this.from(), this.to(), "");
            } else if (this.caret > 0) {
                this.replace(word ? this.wordStart() : this.caret - 1, this.caret, "");
            }
        } else if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            boolean right = key == GLFW.GLFW_KEY_RIGHT;
            if (word) {
                this.caret = right ? this.wordEnd() : this.wordStart();
            } else {
                this.caret = Math.max(0, Math.min(this.text.length(), this.caret + (right ? 1 : -1)));
            }
            if (!shift) {
                this.anchor = this.caret;
            }
        } else if (key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END) {
            this.caret = key == GLFW.GLFW_KEY_HOME ? 0 : this.text.length();
            if (!shift) {
                this.anchor = this.caret;
            }
        }
    }

    private int from() {
        return Math.min(this.caret, this.anchor);
    }

    private int to() {
        return Math.max(this.caret, this.anchor);
    }

    private void replace(int from, int to, String with) {
        this.text = this.text.substring(0, from) + with + this.text.substring(to);
        this.caret = from + with.length();
        this.anchor = this.caret;
        this.onChange.accept(this.text);
    }

    /** The start of the word before the caret, or one character back when there is none. */
    private int wordStart() {
        for (int i = Math.max(this.caret - 1, 0); i >= 0 && !this.text.isEmpty(); i--) {
            if ((this.text.charAt(i) == ' ' || i == 0) && Math.abs(this.caret - i) > 1) {
                return i == 0 ? 0 : i + 1;
            }
        }
        return Math.max(0, this.caret - 1);
    }

    /** The end of the word after the caret. */
    private int wordEnd() {
        int last = this.text.length() - 1;
        for (int i = this.caret; i <= last; i++) {
            if ((this.text.charAt(i) == ' ' || i == last) && (Math.abs(this.caret - i) > 1 || i == last)) {
                return i + 1;
            }
        }
        return this.caret;
    }

    private float advance(int end) {
        return HudUx.advance(HudUx.LIGHT18, this.text.substring(0, end));
    }

    /** Draws the field; only inside {@link HudUx#frame}. */
    void draw() {
        boolean six = HudLook.six();
        Ui6Canvas c = HudUx.canvas();
        float textX = this.x + (six ? 10 : 4);
        float textW = this.width - (six ? 20 : 4);
        float caretAt = this.advance(this.caret);
        if (caretAt + this.scroll < 0.0F) {
            this.scroll = -caretAt;
        } else if (caretAt + this.scroll > textW) {
            this.scroll = textW - caretAt;
        }
        this.scroll = Math.max(Math.min(0.0F, textW - this.advance(this.text.length())), Math.min(0.0F, this.scroll));

        float lineHeight = HudUx.height(HudUx.LIGHT18);
        float top = this.y + this.height / 2.0F - lineHeight / 2.0F;
        Ui6Palette palette = Ui6Palette.light();
        if (six) {
            float radius = Math.min(Ui6Tokens.radius("field"), this.height / 2.0F);
            c.shadow(this.x, this.y, this.width, this.height, radius, Ui6Tokens.shadow("card"));
            c.roundRect(this.x, this.y, this.width, this.height, radius, palette.surface(), Ui6Tokens.size("fieldBorder"), Ui6Theme.accent());
        }

        HudUx.clip(this.x, this.y, this.width, this.height);
        float left = textX + this.scroll;
        if (this.caret != this.anchor) {
            float a = this.advance(this.from());
            float b = this.advance(this.to());
            HudUx.rect(left + a, top, b - a, lineHeight, six ? HudLook.alpha(Ui6Theme.accent(), 0.28F) : SELECTION);
        }
        int ink = six ? palette.ink() : HudLook.alpha(INK, 0.9F);
        if (this.text.isEmpty()) {
            HudUx.text(HudUx.LIGHT18, left, top, this.placeholder, six ? palette.faint() : HudLook.alpha(INK, 0.45F));
        } else {
            HudUx.text(HudUx.LIGHT18, left, top, this.text, ink);
        }
        boolean blink = SigmaClock.millis() % 1000L > 500L;
        HudUx.rect(left + caretAt - (this.text.isEmpty() ? 0 : 1), top + 2.0F, 1.0F, lineHeight - 3.0F,
                HudLook.alpha(ink, blink ? 0.8F : 0.1F));
        HudUx.unclip();

        if (!six) {
            HudUx.rect(this.x, this.y + this.height - 2, this.width, 2.0F, UNDERLINE);
        }
    }
}
