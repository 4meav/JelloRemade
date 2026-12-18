package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The base of a UI 6 screen: it feeds the pointer, the wheel and the keyboard into its {@link Ui6Context} and turns text
 * input on while a text field has focus. Subclasses only implement {@link #draw}.
 *
 * <p>Vanilla's background dim and blur are off; draw your own ({@code ui.dimWorld(0.45F)} for the blurred world, or a full
 * fill). Escape closes the screen unless a dialog, a menu or a text field wants it first.
 */
public abstract class Ui6Screen extends Screen {
    protected final Ui6Context ui = new Ui6Context();
    private boolean textInput;

    protected Ui6Screen(Component title) {
        super(title);
    }

    /** Draws the whole screen, back to front, every frame. */
    protected abstract void draw(Ui6Context ui);

    /**
     * Logical units per unit you draw in. 1 is plain logical units (1 px at 1080p); 1.5 lets a screen use the pixel values
     * of a 1280 x 720 design board as they are.
     */
    protected float density() {
        return 1.0F;
    }

    /**
     * How far in from the right edge the toasts stack while this screen is open, in the units it draws in: the width of a
     * right-hand sidebar they should not cover. Asked every frame.
     */
    protected float toastInsetRight() {
        return 0.0F;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        float density = this.density();
        if (this.ui.begin(graphics, density, Ui6Scale.mouseX() / density, Ui6Scale.mouseY() / density)) {
            this.draw(this.ui);
            this.ui.overlay(() -> Ui6Toasts.draw(this.ui, true, this.toastInsetRight()));
        }

        this.ui.end();
        this.syncTextInput();
    }

    /** SDL only delivers typed characters while text input is on. */
    private void syncTextInput() {
        boolean wanted = this.ui.input.isCapturingText();
        if (wanted && !this.textInput) {
            this.minecraft.textInputManager().startTextInput(this);
        } else if (!wanted && this.textInput) {
            this.minecraft.textInputManager().stopTextInput(this);
        }

        this.textInput = wanted;
    }

    @Override
    public void removed() {
        if (this.textInput) {
            this.minecraft.textInputManager().stopTextInput(this);
            this.textInput = false;
        }

        super.removed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.ui.input.mouseDown(doubleClick);
            return true;
        }

        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            this.ui.input.rightDown();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.ui.input.mouseUp();
            return true;
        }

        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            this.ui.input.rightUp();
            return true;
        }

        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.ui.input.addScroll(scrollX, scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return this.ui.input.keyPressed(event) || super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return this.ui.input.charTyped(event) || super.charTyped(event);
    }
}
