package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What the Network screens share: UI 6 input and springs, text fields (with text input switched on while one has focus),
 * Escape stepping back, and no vanilla background. The HUD's toasts draw over these screens through
 * {@link NetworkOverlay}.
 */
public abstract class NetScreen extends Screen {
    protected final Ui6Input input = new Ui6Input();
    protected final Ui6Anim anim = new Ui6Anim();
    private boolean textInput;

    protected NetScreen(String title) {
        super(Component.literal(title));
    }

    /** Draws the screen; {@code width}/{@code height} are the window in logical units. */
    protected abstract void draw(NetStyle.Ui ui, float width, float height);

    /** The text fields that can hold focus. */
    protected List<TextEntry> fields() {
        return List.of();
    }

    /** Enter in a focused field. */
    protected void submit(TextEntry field) {
    }

    /** One step back (a popover, a sub view); false when there is nothing left but closing. */
    protected boolean back() {
        return false;
    }

    public float pointerX() {
        return this.input.pointerX();
    }

    public float pointerY() {
        return this.input.pointerY();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.input.beginFrame(Ui6Scale.mouseX(), Ui6Scale.mouseY());
        try (Ui6Canvas canvas = new Ui6Canvas(graphics)) {
            if (canvas.isEnabled()) {
                draw(new NetStyle.Ui(canvas, this.input, this.anim), canvas.rootWidth(), canvas.rootHeight());
            }
        }

        syncTextInput();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Each screen draws its own dim or blur.
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            fields().forEach(field -> field.focus(false));
            this.input.mouseDown();
        }

        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0) {
            this.input.mouseUp();
        }

        return true;
    }

    private @Nullable TextEntry focused() {
        for (TextEntry field : fields()) {
            if (field.focused()) {
                return field;
            }
        }

        return null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        TextEntry field = focused();
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (field != null) {
                field.focus(false);
            } else if (!back()) {
                onClose();
            }

            return true;
        }

        if (field != null) {
            if (event.isConfirmation()) {
                submit(field);
            } else {
                field.keyPressed(event);
            }

            return true;
        }

        if (NetworkEntry.isFriendsKey(event)) {
            onClose();
            return true;
        }

        return this.input.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        TextEntry field = focused();
        return field != null && field.charTyped(event);
    }

    private void syncTextInput() {
        boolean wanted = focused() != null;
        if (wanted != this.textInput) {
            if (wanted) {
                this.minecraft.textInputManager().startTextInput(this);
            } else {
                this.minecraft.textInputManager().stopTextInput(this);
            }

            this.textInput = wanted;
        }
    }

    @Override
    public void removed() {
        if (this.textInput) {
            this.minecraft.textInputManager().stopTextInput(this);
            this.textInput = false;
        }

        super.removed();
    }
}
