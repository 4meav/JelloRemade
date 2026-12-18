package com.mentalfrostbyte.jello.gui.impl.jello.via;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Jello Portal version slider. Upstream used a vanilla {@code SliderPercentageOption} widget (one stop per
 * version, the version name as the caption); this is the same on 26.3's vanilla slider. Moving it calls
 * {@code onPick} for the stop it lands on; it never changes the version by itself.
 */
public final class JelloPortalSlider extends AbstractSliderButton {
    private final List<TargetVersion> stops;
    private final Consumer<TargetVersion> onPick;
    private int index;
    private boolean held;

    public JelloPortalSlider(int x, int y, int width, List<TargetVersion> stops, TargetVersion selected, Consumer<TargetVersion> onPick) {
        super(x, y, width, PortalLayout.SLIDER_HEIGHT, Component.empty(), 0.0);
        this.stops = List.copyOf(stops);
        this.onPick = onPick;
        this.index = Math.max(0, this.stops.indexOf(selected));
        this.value = this.valueOf(this.index);
        this.updateMessage();
    }

    public TargetVersion selected() {
        return this.stops.get(this.index);
    }

    public List<TargetVersion> stops() {
        return this.stops;
    }

    /** Follows a version changed elsewhere (ViaFabricPlus' screen, a connect), unless the user is dragging. */
    public void sync(TargetVersion current) {
        if (this.held) {
            return;
        }
        int found = this.stops.indexOf(current);
        if (found >= 0 && found != this.index) {
            this.index = found;
            this.value = this.valueOf(found);
            this.updateMessage();
        }
    }

    /** Moves to {@code version} as if the user picked it (development harness). */
    public void pick(TargetVersion version) {
        int found = this.stops.indexOf(version);
        if (found >= 0) {
            this.setValue(this.valueOf(found));
        }
    }

    private double valueOf(int stop) {
        return this.stops.size() <= 1 ? 0.0 : (double) stop / (this.stops.size() - 1);
    }

    private int stopOf(double value) {
        return this.stops.size() <= 1 ? 0 : (int) Math.round(value * (this.stops.size() - 1));
    }

    /** Jello 6 draws the slider on UI 6; Jello 5 keeps vanilla's. */
    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        if (VanillaUi.six()) {
            VanillaUi.draw(graphics, c -> VanillaUi.slider(c, this, this.value));
            this.handleCursor(graphics);
        } else {
            super.extractWidgetRenderState(graphics);
        }
    }

    @Override
    protected void updateMessage() {
        this.setMessage(Component.literal(this.selected().name()));
    }

    @Override
    protected void applyValue() {
        int stop = this.stopOf(this.value);
        this.value = this.valueOf(stop); // snap, like the old option slider's step of 1
        if (stop != this.index) {
            this.index = stop;
            this.onPick.accept(this.stops.get(stop));
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // One stop per arrow press (the vanilla step is one pixel, which rounds back to the same stop).
        if (this.canChangeValue && (event.isLeft() || event.isRight())) {
            int stop = Math.clamp(this.index + (event.isLeft() ? -1 : 1), 0, this.stops.size() - 1);
            this.setValue(this.valueOf(stop));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        this.held = true;
        super.onClick(event, doubleClick);
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        this.held = false;
        super.onRelease(event);
    }
}
