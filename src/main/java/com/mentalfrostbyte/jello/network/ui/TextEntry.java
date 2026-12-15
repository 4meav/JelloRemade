package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.StringUtil;

/**
 * A single-line text field's state and text drawing (UI 6 has no text widget yet). The caret stays at the end; the owner
 * draws the box, routes key and character events here while the field has focus, and reads {@link #text()}.
 */
public final class TextEntry {
    private final int limit;
    private final StringBuilder text = new StringBuilder();
    private boolean focused;

    public TextEntry(int limit) {
        this.limit = limit;
    }

    public String text() {
        return this.text.toString();
    }

    public void clear() {
        this.text.setLength(0);
    }

    public boolean focused() {
        return this.focused;
    }

    public void focus(boolean value) {
        this.focused = value;
    }

    public boolean charTyped(CharacterEvent event) {
        if (!this.focused || !StringUtil.isAllowedChatCharacter(event.codepoint())) {
            return false;
        }

        if (this.text.length() + Character.charCount(event.codepoint()) <= this.limit) {
            this.text.appendCodePoint(event.codepoint());
        }

        return true;
    }

    /** Editing keys; Enter and Escape are the owner's. */
    public boolean keyPressed(KeyEvent event) {
        if (!this.focused) {
            return false;
        }

        if (event.key() == InputConstants.KEY_BACKSPACE) {
            if (event.hasControlDown()) {
                int space = this.text.toString().stripTrailing().lastIndexOf(' ');
                this.text.setLength(Math.max(0, space + 1));
            } else if (!this.text.isEmpty()) {
                this.text.setLength(this.text.length() - Character.charCount(this.text.codePointBefore(this.text.length())));
            }

            return true;
        }

        if (event.key() == InputConstants.KEY_V && event.hasControlDown()) {
            String paste = StringUtil.filterText(Minecraft.getInstance().keyboardHandler.getClipboard());
            this.text.append(paste, 0, Math.min(paste.length(), this.limit - this.text.length()));
            return true;
        }

        return false;
    }

    /**
     * The text (or the placeholder) with a blinking caret, vertically centred on {@code centreY} and kept inside
     * {@code width}: a long line shows its end.
     */
    public void draw(Ui6Canvas canvas, Ui6Font font, float x, float centreY, float width, float size, int color,
                     int placeholderColor, String placeholder) {
        float y = centreY - font.lineHeight(size) / 2.0F;
        if (this.text.isEmpty() && !this.focused) {
            canvas.text(font, placeholder, x, y, size, placeholderColor, Ui6Canvas.Align.LEFT);
            return;
        }

        String shown = this.text.toString();
        while (!shown.isEmpty() && font.width(shown, size) > width - 3.0F) {
            shown = shown.substring(1);
        }

        float end = x;
        if (this.text.isEmpty()) {
            canvas.text(font, placeholder, x + 3.0F, y, size, placeholderColor, Ui6Canvas.Align.LEFT);
        } else {
            canvas.text(font, shown, x, y, size, color, Ui6Canvas.Align.LEFT);
            end += font.width(shown, size) + 1.0F;
        }

        if (this.focused && System.currentTimeMillis() % 1000 < 550) {
            canvas.rect(end, centreY - size * 0.6F, 1.2F, size * 1.2F, color);
        }
    }
}
