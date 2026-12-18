package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.platform.InputConstants;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Key field for a {@code KeybindSetting} (new in the port; the old client had no per-setting keys). Drawn like the
 * settings {@link TextField}: the key's name over a thin underline that brightens while the field waits for a key.
 * <p>Click it, then press a key, or click a mouse button on it, to bind that. Backspace or Delete unbinds. Escape stops
 * waiting (the ClickGUI also closes on Escape, as it does from any element). Values are {@link KeyManager} key names.
 */
public class KeybindField extends Element {
    private static String waitingText() {
        return JelloText.t("screens.keybindField.waiting", "Press a key...");
    }

    private static String noneText() {
        return JelloText.t("screens.keybindField.none", "None");
    }

    private String keyName;
    private float focusAnim;

    public KeybindField(CustomGuiScreen parent, String name, int x, int y, int width, int height, String keyName) {
        super(parent, name, x, y, width, height, TextField.field20741, "", ResourceRegistry.JelloLightFont18, false);
        this.keyName = keyName;
    }

    public String getKeyName() {
        return this.keyName;
    }

    public void setKeyName(String keyName) {
        this.keyName = keyName;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (this.isFocused()) {
            // A mouse button clicked on the field while it waits is the new key.
            this.bind(KeyManager.migrateGlfwKey(mouseButton));
            return true;
        }

        // Focuses the field: it now waits for a key.
        return super.onClick(mouseX, mouseY, mouseButton);
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (!this.isFocused()) {
            return;
        }

        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> this.setFocused(false);
            case GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_DELETE -> this.bind(KeyManager.UNBOUND);
            default -> this.bind(KeyManager.migrateGlfwKey(keyCode));
        }
    }

    private void bind(String keyName) {
        this.setFocused(false);
        if (keyName != null) {
            this.keyName = keyName;
            this.callUIHandlers();
        }
    }

    private boolean isBound() {
        return this.keyName != null && !KeyManager.UNBOUND.equals(this.keyName);
    }

    private static String displayName(String keyName) {
        try {
            return InputConstants.getKey(keyName).getDisplayName().getString();
        } catch (IllegalArgumentException e) {
            return keyName;
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.focusAnim = this.focusAnim + ((!this.isFocused() ? 0.0F : 1.0F) - this.focusAnim) / 2.0F;
    }

    @Override
    public void draw(float partialTicks) {
        boolean waiting = this.isFocused();
        String label = waiting ? waitingText() : this.isBound() ? displayName(this.keyName) : noneText();
        float alpha = waiting ? 0.45F : this.isBound() ? 0.8F : 0.3F;
        boolean six = GuiUx.six();
        if (six) {
            float radius = GuiUx.radius("field");
            int fill = GuiUx.alpha(GuiUx.palette().field(), partialTicks);
            int border = GuiUx.alpha(GuiUx.accent(), partialTicks * this.focusAnim);
            GuiUx.draw(c -> c.roundRect(this.xA - 4, this.yA, this.widthA + 4, this.heightA, radius, fill, 1.5F, border));
        }
        GuiUx.text(
                this.font,
                (float) (this.xA + 4),
                (float) (this.yA + this.heightA / 2),
                RegistryPicker.fit(label, this.widthA - 8),
                RenderUtil2.applyAlpha(this.textColor.getTextColor(), alpha * partialTicks),
                this.textColor.method19411(),
                this.textColor.method19413()
        );
        // The settings TextField's underline.
        if (!six) {
            GuiUx.rect(
                    (float) this.xA,
                    (float) (this.yA + this.heightA - 2),
                    (float) (this.xA + this.widthA),
                    (float) (this.yA + this.heightA),
                    RenderUtil2.applyAlpha(this.textColor.getPrimaryColor(), (this.focusAnim / 2.0F + 0.5F) * partialTicks)
            );
        }
        super.draw(partialTicks);
    }
}
