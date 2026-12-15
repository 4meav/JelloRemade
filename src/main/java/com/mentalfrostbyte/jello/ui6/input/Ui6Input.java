package com.mentalfrostbyte.jello.ui6.input;

import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pointer and keyboard state for immediate-mode widgets, in <b>logical units</b> (the same ones everything is drawn in, so
 * a hit rectangle is the drawn rectangle at any GUI scale).
 *
 * <p>Per frame: {@link #beginFrame} with the pointer position, then each widget calls {@link #widget} with its rectangle and
 * an id and gets its {@link State} back. Screen callbacks feed {@link #mouseDown}, {@link #mouseUp} and {@link #keyPressed}.
 *
 * <p><b>Hit-testing.</b> Which widget is under the pointer ("hot") is decided at the start of the frame from the rectangles
 * registered during the <i>previous</i> frame: the last one registered (drawn last, so on top) that contains the pointer wins.
 * Overlapping widgets therefore never both react, at the price of one frame of latency, which is invisible.
 * A press makes the hot widget active; releasing over the same widget is a click. Tab moves the keyboard focus through the
 * focusable widgets in drawing order, Enter and Space click the focused one.
 *
 * <p>Rectangles are root coordinates: pass them as the widget will appear on the screen, not in a canvas' local transform.
 */
public final class Ui6Input {
    /** What a widget learns about itself this frame. */
    public record State(boolean hovered, boolean pressed, boolean clicked, boolean focused, boolean focusVisible) {
    }

    private record Entry(Object id, float x, float y, float w, float h, boolean focusable) {
        boolean contains(float px, float py) {
            return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
        }
    }

    private float pointerX = -1.0F;
    private float pointerY = -1.0F;
    private boolean pointerDown;
    private @Nullable Object hot;
    private @Nullable Object active;
    private @Nullable Object focus;
    private boolean focusVisible;
    private @Nullable Object pendingClick;
    private @Nullable Object clickedNow;
    private List<Entry> registered = new ArrayList<>();
    private List<Entry> building = new ArrayList<>();

    /** Starts a frame: pointer position in logical units. Resolves the hot widget from last frame's rectangles. */
    public void beginFrame(float pointerX, float pointerY) {
        this.pointerX = pointerX;
        this.pointerY = pointerY;
        List<Entry> swap = this.registered;
        this.registered = this.building;
        this.building = swap;
        this.building.clear();

        this.hot = null;
        for (Entry entry : this.registered) {
            if (entry.contains(pointerX, pointerY)) {
                this.hot = entry.id();
            }
        }

        this.clickedNow = this.pendingClick;
        this.pendingClick = null;
    }

    /** Registers a widget's rectangle for this frame and returns its state. */
    public State widget(Object id, float x, float y, float w, float h, boolean focusable) {
        this.building.add(new Entry(id, x, y, w, h, focusable));
        boolean hovered = id.equals(this.hot);
        boolean pressed = this.pointerDown && id.equals(this.active) && hovered;
        boolean clicked = id.equals(this.clickedNow);
        boolean focused = focusable && id.equals(this.focus);
        return new State(hovered, pressed, clicked, focused, focused && this.focusVisible);
    }

    // ------------------------------------------------------------------------------------------------ events

    /** The primary button went down. Returns true when it hit a widget (the event is used up). */
    public boolean mouseDown() {
        this.pointerDown = true;
        this.active = this.hot;
        this.focusVisible = false;
        if (this.hot != null) {
            for (Entry entry : this.registered) {
                if (entry.id().equals(this.hot)) {
                    this.focus = entry.focusable() ? this.hot : null;
                    break;
                }
            }

            return true;
        }

        this.focus = null;
        return false;
    }

    /** The primary button went up. Returns true when it ended a press on a widget. */
    public boolean mouseUp() {
        this.pointerDown = false;
        Object was = this.active;
        this.active = null;
        if (was != null) {
            if (was.equals(this.hot)) {
                this.pendingClick = was;
            }

            return true;
        }

        return false;
    }

    /** Tab, Shift+Tab, Enter and Space. Returns true when the key was used. */
    public boolean keyPressed(KeyEvent event) {
        if (event.isCycleFocus()) {
            this.cycleFocus(!event.hasShiftDown());
            return true;
        }

        if ((event.isConfirmation() || event.isSelection()) && this.focus != null) {
            this.pendingClick = this.focus;
            this.focusVisible = true;
            return true;
        }

        return false;
    }

    private void cycleFocus(boolean forward) {
        List<Object> ids = new ArrayList<>();
        for (Entry entry : this.registered) {
            if (entry.focusable()) {
                ids.add(entry.id());
            }
        }

        if (ids.isEmpty()) {
            this.focus = null;
            return;
        }

        int at = this.focus == null ? -1 : ids.indexOf(this.focus);
        int next = at < 0 ? (forward ? 0 : ids.size() - 1) : Math.floorMod(at + (forward ? 1 : -1), ids.size());
        this.focus = ids.get(next);
        this.focusVisible = true;
    }

    // ------------------------------------------------------------------------------------------------ queries

    public @Nullable Object hot() {
        return this.hot;
    }

    public @Nullable Object focus() {
        return this.focus;
    }

    public void clearFocus() {
        this.focus = null;
        this.focusVisible = false;
    }

    public float pointerX() {
        return this.pointerX;
    }

    public float pointerY() {
        return this.pointerY;
    }
}
