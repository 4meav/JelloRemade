package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A Jello AI screen: the 1920 x 1080 board centred in the window (scaled down when the window is smaller), over the
 * blurred world. Escape goes back to the screen it came from.
 */
public abstract class AiScreen extends Ui6Screen implements HubContent {
    protected final @Nullable Screen parent;
    /** The board's top-left in the units the screen draws in. */
    protected float ox;
    protected float oy;
    /** A dialog over the board (server rules), or null. */
    private @Nullable AiDialog dialog;

    protected AiScreen(String title, @Nullable Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    /** The part of the 1920 x 1080 board the screen's card takes; in the Jello Hub it fills the page. */
    public record Board(float x, float y, float w, float h) {
        static final Board WIDE = new Board(160.0F, 196.0F, 1600.0F, 724.0F);
    }

    protected Board board() {
        return Board.WIDE;
    }

    /** Null: a screen of its own, everywhere. */
    @Override
    public @Nullable HubPage hubPage() {
        return null;
    }

    @Override
    public @Nullable String hubBackLabel() {
        HubContent from = JelloHub.content(this.parent);
        return from == null ? null : from.hubTitle() != null ? from.hubTitle() : from.hubPage().label();
    }

    @Override
    public void hubBack() {
        if (this.parent != null) {
            this.onClose();
        } else {
            JelloHub.go(this.hubPage());
        }
    }

    @Override
    public boolean hubTyping() {
        return this.ui.input.isCapturingText();
    }

    @Override
    public boolean hubModal() {
        return this.hasDialog();
    }

    /** Drawn as a page of the Jello Hub. */
    protected final boolean inHub() {
        return JelloHub.shown(this);
    }

    @Override
    protected float density() {
        if (this.inHub()) {
            Board b = this.board();
            return JelloHub.density() * Math.min(1.0F, Math.min(JelloHub.PANE_W / b.w(), JelloHub.PANE_H / b.h()));
        }

        return Math.min(1.0F, Math.min(Ui6Scale.logicalWidth() / AiKit.BOARD_W, Ui6Scale.logicalHeight() / AiKit.BOARD_H));
    }

    @Override
    protected final void draw(Ui6Context ui) {
        if (this.alwaysSix() || this.inHub()) {
            com.mentalfrostbyte.jello.ui6.JelloUi.jello6(() -> this.drawAll(ui));
        } else {
            this.drawAll(ui);
        }
    }

    /** True for screens that never had a Jello 5 version: they keep the Jello 6 look in both styles. */
    protected boolean alwaysSix() {
        return false;
    }

    private void drawAll(Ui6Context ui) {
        this.ox = Math.round((ui.width() - AiKit.BOARD_W) * 0.5F);
        this.oy = Math.round((ui.height() - AiKit.BOARD_H) * 0.5F);
        if (this.inHub()) {
            JelloHub.Pane pane = JelloHub.pane(ui.density());
            Board b = this.board();
            this.ox = pane.x() + (pane.w() - b.w()) * 0.5F - b.x();
            this.oy = pane.y() - b.y();
            JelloHub.draw(ui.graphics(), this);
            AiKit.page(() -> this.drawBoard(ui));
        } else {
            AiKit.background(ui);
            this.drawBoard(ui);
        }

        AiDialog shown = this.dialog;
        if (shown != null) {
            shown.draw(ui, this);
        }
    }

    /** Shows {@code dialog} over the board until {@link #closeDialog()}. */
    public void showDialog(AiDialog dialog) {
        this.dialog = dialog;
    }

    public void closeDialog() {
        this.dialog = null;
    }

    public boolean hasDialog() {
        return this.dialog != null;
    }

    /** Something drawn over a Jello AI screen that takes every click while it is up. */
    public interface AiDialog {
        void draw(Ui6Context ui, AiScreen host);
    }

    /** Draws the board; add {@link #ox} and {@link #oy} to board positions. */
    protected abstract void drawBoard(Ui6Context ui);

    @Override
    public void onClose() {
        JelloHub.leave(this, this.parent);
    }

    protected void open(Screen screen) {
        this.minecraft.gui.setScreen(screen);
    }

    /** Shift held: start tiles and places queue instead of starting. */
    public static boolean shift() {
        return net.minecraft.client.Minecraft.getInstance().hasShiftDown();
    }
}
