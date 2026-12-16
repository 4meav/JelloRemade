package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * What the Network screens share on top of the kit's {@link Ui6Screen}: board pixels (smaller in a window too small for
 * the screen), Escape stepping back before it closes, and the friends key closing again.
 */
public abstract class NetScreen extends Ui6Screen {
    private final float designWidth;
    private final float designHeight;

    /** {@code designWidth} x {@code designHeight} is the room the screen needs, in board pixels. */
    protected NetScreen(String title, float designWidth, float designHeight) {
        super(Component.literal(title));
        this.designWidth = designWidth;
        this.designHeight = designHeight;
    }

    /** Draws the screen; {@code width}/{@code height} are the window in board pixels. */
    protected abstract void paint(NetStyle.Ui ui, float width, float height);

    /** One step back (a popover, a sub view); false when there is nothing left but closing. */
    protected boolean back() {
        return false;
    }

    protected final Ui6Context kit() {
        return this.ui;
    }

    public float pointerX() {
        return this.ui.input.pointerX();
    }

    public float pointerY() {
        return this.ui.input.pointerY();
    }

    @Override
    protected float density() {
        float unit = Ui6Scale.get();
        float fit = Math.min(Ui6Scale.framebufferWidth() / unit / this.designWidth,
                Ui6Scale.framebufferHeight() / unit / this.designHeight);
        return Math.max(0.75F, Math.min(NetStyle.BOARD, fit));
    }

    @Override
    protected void draw(Ui6Context kit) {
        paint(new NetStyle.Ui(kit.canvas(), kit, kit.anim), kit.width(), kit.height());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // While a text field has focus the keys are its: Escape only leaves the field.
        if (!this.ui.input.isCapturingText()) {
            if (event.isEscape() && back()) {
                return true;
            }

            if (NetworkEntry.isFriendsKey(event)) {
                onClose();
                return true;
            }
        }

        return super.keyPressed(event);
    }
}
