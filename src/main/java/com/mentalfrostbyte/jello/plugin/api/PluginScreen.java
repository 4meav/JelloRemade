package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * A plugin's own full screen, drawn with Jello UI 6. Extend it, implement {@code draw(Ui6Context ui)} (called every frame,
 * back to front; the widget kit is in {@code docs/jello6/UI_ENGINE.md}, section 16) and show it with
 * {@link PluginContext#openScreen}, or give it a name with {@link PluginContext#registerScreen} so the player can open it
 * from Spotlight or bind a key to it.
 *
 * <p>An exception from {@code draw} or from one of the {@code on...} hooks turns the plugin off, as everywhere else in the
 * plugin API, and the screen closes; so does stopping the plugin while its screen is open. Put your code in those hooks:
 * other methods of Minecraft's {@code Screen} are called by the game directly, and Jello does not catch errors in them.
 *
 * <p>The screen does not pause the game, and Escape closes it once no dialog, menu or text field wants the key. Override
 * {@code onClose()} to go back to another screen instead, and {@code isPauseScreen()} to pause singleplayer.
 */
public abstract class PluginScreen extends Ui6Screen {
    private @Nullable PluginInfo plugin;

    protected PluginScreen(String title) {
        super(Component.literal(title));
        this.plugin = PluginManager.ownerInfo(this.getClass());
    }

    /** The plugin this screen belongs to; null for a screen from a nested jar that Jello has not opened yet. */
    public final @Nullable PluginInfo plugin() {
        return this.plugin;
    }

    /** Set by Jello when it opens the screen. */
    public final void attach(PluginInfo plugin) {
        this.plugin = plugin;
    }

    /** The screen was put up (also when the player comes back to it from another screen). */
    protected void onOpen() {
    }

    /** The screen went away: closed, or replaced by another one. Not called when the plugin stopped ({@code onDisable} is). */
    protected void onClosed() {
    }

    /** Once a client tick (20 a second) while the screen is up. */
    protected void onTick() {
    }

    /** A key that no widget, dialog or text field took. Return true when you used it. */
    protected boolean onKey(KeyEvent event) {
        return false;
    }

    /* What the game calls */

    private boolean live() {
        return PluginManager.isRunning(this.plugin);
    }

    /** Runs {@code body} while the plugin runs; an exception turns the plugin off. False when it did not run or threw. */
    private boolean guard(String what, BooleanSupplier body) {
        if (!this.live()) {
            return false;
        }
        try {
            return body.getAsBoolean();
        } catch (Throwable exception) {
            PluginManager.reportScreenError(this, what, exception);
            return false;
        }
    }

    private void guardRun(String what, Runnable body) {
        this.guard(what, () -> {
            body.run();
            return true;
        });
    }

    @Override
    public final void added() {
        super.added();
        this.guardRun("opening", this::onOpen);
    }

    @Override
    public final void removed() {
        super.removed();
        this.guardRun("closing", this::onClosed);
        PluginManager.screenClosed(this.plugin);
    }

    @Override
    public final void tick() {
        super.tick();
        if (!this.live()) {
            this.minecraft.gui.setScreen(null);
            return;
        }
        this.guardRun("ticking", this::onTick);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics) {
        this.guardRun("drawing", () -> super.extractRenderState(graphics));
    }

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return this.guard("a click", () -> super.mouseClicked(event, doubleClick));
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        return this.guard("a click", () -> super.mouseReleased(event));
    }

    @Override
    public final boolean keyPressed(KeyEvent event) {
        return this.guard("a key", () -> this.ui.input.keyPressed(event) || this.onKey(event) || super.keyPressed(event));
    }

    @Override
    public final boolean charTyped(CharacterEvent event) {
        return this.guard("typing", () -> super.charTyped(event));
    }
}
