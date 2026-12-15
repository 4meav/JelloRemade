package com.mentalfrostbyte.jello.atlas.ui;

import com.mojang.blaze3d.platform.InputConstants;

/** A one-line text being typed: the screen feeds it characters while it has focus. */
public final class TextInput {
    private final StringBuilder text = new StringBuilder();
    private final String placeholder;
    private final int limit;

    public TextInput(String placeholder, int limit) {
        this.placeholder = placeholder;
        this.limit = limit;
    }

    public String text() {
        return this.text.toString();
    }

    public void set(String value) {
        this.text.setLength(0);
        this.text.append(value, 0, Math.min(value.length(), this.limit));
    }

    public void type(int codepoint) {
        if (!Character.isISOControl(codepoint) && this.text.length() < this.limit) {
            this.text.appendCodePoint(codepoint);
        }
    }

    /** Backspace; true when the key was used. */
    public boolean key(int key, boolean control) {
        if (key == InputConstants.KEY_BACKSPACE) {
            if (control) {
                this.text.setLength(0);
            } else if (this.text.length() > 0) {
                this.text.setLength(this.text.length() - Character.charCount(this.text.codePointBefore(this.text.length())));
            }
            return true;
        }
        return false;
    }

    /** The text (or its placeholder) with a blinking caret when focused, vertically centred on cy. */
    public void draw(Paint p, float x, float cy, float maxWidth, float size, boolean focused) {
        boolean empty = this.text.length() == 0;
        String shown = empty ? this.placeholder : this.text.toString();
        while (!empty && shown.length() > 1 && p.textWidth(shown, size, Paint.Weight.LIGHT) > maxWidth) {
            shown = shown.substring(1);
        }
        float width = 0;
        if (empty) {
            p.mid(shown, x, cy, size, Style.ink3(), Paint.Weight.LIGHT);
        } else {
            width = p.mid(shown, x, cy, size, Style.ink(), Paint.Weight.LIGHT);
        }
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) {
            p.rect(x + width + 1, cy - size * 0.6F, 1.2F, size * 1.2F, Style.accent());
        }
    }
}
