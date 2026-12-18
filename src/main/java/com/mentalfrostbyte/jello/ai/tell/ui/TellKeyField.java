package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellKey;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/**
 * Where a key is pasted (boards t04b, t05b and t05c): it is masked the moment it arrives ("sk-ant-api03-••••7e21") and
 * never shown whole. Ctrl+V or Paste puts the clipboard in; Backspace empties it. The key stays in memory here until
 * the screen saves it to the vault.
 */
final class TellKeyField {
    private final Object id = new Object();
    private String key = "";

    String key() {
        return this.key;
    }

    boolean isEmpty() {
        return this.key.isEmpty();
    }

    void clear() {
        this.key = "";
    }

    /** Puts what is on the clipboard in. */
    void paste() {
        this.key = TellKey.clean(Minecraft.getInstance().keyboardHandler.getClipboard());
    }

    /** Puts {@code key} in, as if pasted (the capture harness). */
    void set(String key) {
        this.key = TellKey.clean(key);
    }

    void focus(Ui6Context ui) {
        ui.input.focus(this.id);
    }

    /**
     * The field, {@code w} by {@code h}: a lock, the masked key or {@code placeholder}, and once something is in it,
     * whether it looks like {@code provider}'s key.
     */
    void draw(Ui6Context ui, float x, float y, float w, float h, TellProvider provider, String placeholder, float size) {
        Ui6Input.State st = ui.input.widget(this.id, x, y, w, h, true);
        boolean focused = this.id.equals(ui.input.focus());
        if (st.hovered()) {
            ui.cursor(CursorTypes.IBEAM);
        }

        if (focused) {
            ui.input.captureText(this.id);
            for (KeyEvent event : ui.input.keys(this.id)) {
                if (event.isPaste()) {
                    this.paste();
                } else if (event.key() == InputConstants.KEY_BACKSPACE || event.key() == InputConstants.KEY_DELETE) {
                    this.key = "";
                }
            }

            String typed = ui.input.typed(this.id);
            if (!typed.isEmpty()) {
                this.key = TellKey.clean(this.key + typed);
            }
        }

        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        if (six) {
            c.roundRect(x, y, w, h, AiLook.rField(), AiLook.field());
            if (focused) {
                c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, AiLook.rField() + 1.0F, 0, 2.0F, AiLook.accent(0.6F));
            }
        } else {
            c.rect(x, y + h - 1.0F, w, focused ? 2.0F : 1.0F, focused ? AiLook.accent() : 0x47000000);
        }

        float pad = six ? 14.0F : 2.0F;
        AiIcon.LOCK.draw(c, x + pad, y + (h - 18.0F) * 0.5F, 18.0F, AiLook.faint());
        float tx = x + pad + 28.0F;
        float right = x + w - (six ? 12.0F : 2.0F);
        if (!this.key.isEmpty()) {
            boolean looksRight = TellKey.looksRight(provider, this.key);
            String chip = looksRight ? JelloText.t("ai.tell.key.looksRight", "Looks right")
                    : JelloText.t("ai.tell.key.looksWrong", "Doesn't look like a key");
            AiKit.Chip kind = looksRight ? AiKit.Chip.OK : AiKit.Chip.WA;
            float cw = AiKit.chipWidth(ui, chip, true, 12.0F);
            AiKit.chip(ui, chip, kind, true, right - cw, y + (h - 24.0F) * 0.5F, 24.0F, 12.0F);
            right -= cw + 10.0F;
            AiKit.textFit(ui, AiLook.ui(), masked(this.key), tx, y + (h - size) * 0.5F - 1.0F, size, AiLook.ink(), right - tx);
        } else {
            AiKit.textFit(ui, AiLook.ui(), placeholder, tx, y + (h - size) * 0.5F - 1.0F, size, AiLook.faint(), right - tx);
            if (focused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
                c.rect(tx, y + (h - size) * 0.5F - 2.0F, 1.5F, size + 4.0F, AiLook.accent());
            }
        }
    }

    /** "sk-ant-api03-••••••••••••7e21": the key's kind, twelve dots and its last four characters. */
    static String masked(String key) {
        if (key.length() <= 12) {
            return "•".repeat(Math.max(4, key.length()));
        }

        int head = 0;
        for (int i = 0; i < Math.min(14, key.length() - 8); i++) {
            if (key.charAt(i) == '-' || key.charAt(i) == '_') {
                head = i + 1;
            }
        }

        return key.substring(0, head) + "•".repeat(12) + key.substring(key.length() - 4);
    }
}
