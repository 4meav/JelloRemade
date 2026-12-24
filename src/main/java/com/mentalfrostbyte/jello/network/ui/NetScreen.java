package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What the Network screens share on top of the kit's {@link Ui6Screen}: board pixels (smaller in a window too small for
 * the screen), Escape stepping back before it closes, and the friends key closing again. A screen that is a page of the
 * Jello Hub draws in the hub's pane instead, always in the Jello 6 look.
 */
public abstract class NetScreen extends Ui6Screen implements HubContent {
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

    /** Draws the screen as a page of the Jello Hub, in {@code pane}. */
    protected void paintPage(NetStyle.Ui ui, JelloHub.Pane pane) {
    }

    /** The scale of {@link #paintPage}: board pixels of the hub per unit. */
    protected float pageScale() {
        return NetStyle.BOARD;
    }

    @Override
    public @Nullable HubPage hubPage() {
        return null;
    }

    @Override
    public boolean hubTyping() {
        return this.ui.input.isCapturingText();
    }

    /** Drawn as a page of the Jello Hub. */
    protected final boolean inHub() {
        return JelloHub.shown(this);
    }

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
        if (inHub()) {
            return JelloHub.density() * pageScale();
        }

        float unit = Ui6Scale.get();
        float fit = Math.min(Ui6Scale.framebufferWidth() / unit / this.designWidth,
                Ui6Scale.framebufferHeight() / unit / this.designHeight);
        return Math.max(0.75F, Math.min(NetStyle.BOARD, fit));
    }

    @Override
    protected void draw(Ui6Context kit) {
        if (inHub()) {
            JelloUi.jello6(() -> {
                JelloHub.draw(kit.graphics(), this);
                paintPage(new NetStyle.Ui(kit.canvas(), kit, kit.anim), JelloHub.pane(kit.density()));
            });
            return;
        }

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
                if (inHub()) {
                    JelloHub.close();
                } else {
                    onClose();
                }

                return true;
            }
        }

        return super.keyPressed(event);
    }
}
