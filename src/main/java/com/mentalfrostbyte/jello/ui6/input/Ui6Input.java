package com.mentalfrostbyte.jello.ui6.input;

import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Pointer and keyboard state for immediate-mode widgets, in the units everything is drawn in (so a hit rectangle is the
 * drawn rectangle at any GUI scale).
 *
 * <p>Per frame: {@link #beginFrame} with the pointer position, then each widget calls {@link #widget} with its rectangle and
 * an id and gets its {@link State} back. Screen callbacks feed {@link #mouseDown}, {@link #mouseUp}, {@link #addScroll},
 * {@link #keyPressed} and {@link #charTyped}.
 *
 * <p><b>Hit-testing.</b> Which widget is under the pointer ("hot") is decided at the start of the frame from the rectangles
 * registered during the <i>previous</i> frame: the last one registered (drawn last, so on top) that contains the pointer wins.
 * Overlapping widgets therefore never both react, at the price of one frame of latency, which is invisible.
 * A press makes the hot widget active; releasing over the same widget is a click. Tab moves the keyboard focus through the
 * focusable widgets in drawing order, Enter and Space click the focused one. The wheel works the same way over the
 * {@link #scroll} regions, and Escape goes to the last widget that declared itself {@link #escapable}.
 *
 * <p>Rectangles are root coordinates: pass them as the widget will appear on the screen, not in a canvas' local transform.
 */
public final class Ui6Input {
    /**
     * What a widget learns about itself this frame.
     *
     * @param pressed    held down with the pointer still over it
     * @param held       held down, wherever the pointer is now (drags: sliders, scrubbers, text selection)
     * @param pressedNow the first frame of a press
     */
    public record State(boolean hovered, boolean pressed, boolean clicked, boolean focused, boolean focusVisible,
                        boolean held, boolean rightClicked, boolean doubleClicked, boolean pressedNow) {
    }

    private record Entry(Object id, Ui6Rect rect, boolean focusable) {
    }

    private float pointerX = -1.0F;
    private float pointerY = -1.0F;
    private float deltaX;
    private float deltaY;
    private float pressX;
    private float pressY;
    private boolean pointerDown;
    private @Nullable Object hot;
    private @Nullable Object active;
    private @Nullable Object rightActive;
    private @Nullable Object focus;
    private @Nullable Object dragOwner;
    private boolean focusVisible;
    private @Nullable Object pendingClick;
    private @Nullable Object clickedNow;
    private @Nullable Object pendingRightClick;
    private @Nullable Object rightClickedNow;
    private @Nullable Object pendingPress;
    private @Nullable Object pressedNowId;
    private boolean doubleClick;
    private boolean doubleClickNow;
    private List<Entry> registered = new ArrayList<>();
    private List<Entry> building = new ArrayList<>();

    private List<Entry> scrollRegistered = new ArrayList<>();
    private List<Entry> scrollBuilding = new ArrayList<>();
    private @Nullable Object scrollTarget;
    private @Nullable Object pressScrollTarget;
    private float pendingScrollX;
    private float pendingScrollY;
    private float scrollX;
    private float scrollY;

    private List<KeyEvent> pendingKeys = new ArrayList<>();
    private List<KeyEvent> keysNow = new ArrayList<>();
    private final StringBuilder pendingChars = new StringBuilder();
    private String charsNow = "";
    private @Nullable Object textOwner;
    private @Nullable Object escapeOwner;
    private @Nullable Object pendingEscape;
    private @Nullable Object escapedNow;
    private final Deque<Ui6Rect> clips = new ArrayDeque<>();

    /** Starts a frame: pointer position in drawing units. Resolves the hot widget from last frame's rectangles. */
    public void beginFrame(float pointerX, float pointerY) {
        boolean first = this.pointerX < 0.0F;
        this.deltaX = first ? 0.0F : pointerX - this.pointerX;
        this.deltaY = first ? 0.0F : pointerY - this.pointerY;
        this.pointerX = pointerX;
        this.pointerY = pointerY;

        List<Entry> swap = this.registered;
        this.registered = this.building;
        this.building = swap;
        this.building.clear();
        swap = this.scrollRegistered;
        this.scrollRegistered = this.scrollBuilding;
        this.scrollBuilding = swap;
        this.scrollBuilding.clear();

        this.hot = topmost(this.registered, pointerX, pointerY);
        this.scrollTarget = topmost(this.scrollRegistered, pointerX, pointerY);

        this.clickedNow = this.pendingClick;
        this.pendingClick = null;
        this.rightClickedNow = this.pendingRightClick;
        this.pendingRightClick = null;
        this.pressedNowId = this.pendingPress;
        this.pendingPress = null;
        this.doubleClickNow = this.doubleClick;
        this.doubleClick = false;
        this.scrollX = this.pendingScrollX;
        this.scrollY = this.pendingScrollY;
        this.pendingScrollX = 0.0F;
        this.pendingScrollY = 0.0F;
        List<KeyEvent> keys = this.keysNow;
        this.keysNow = this.pendingKeys;
        this.pendingKeys = keys;
        this.pendingKeys.clear();
        this.charsNow = this.pendingChars.toString();
        this.pendingChars.setLength(0);
        this.escapedNow = this.pendingEscape;
        this.pendingEscape = null;
        this.textOwner = null;
        this.escapeOwner = null;
        this.clips.clear();
    }

    private static @Nullable Object topmost(List<Entry> entries, float x, float y) {
        Object found = null;
        for (Entry entry : entries) {
            if (entry.rect().contains(x, y)) {
                found = entry.id();
            }
        }

        return found;
    }

    private Ui6Rect clipped(float x, float y, float w, float h) {
        Ui6Rect rect = new Ui6Rect(x, y, w, h);
        Ui6Rect clip = this.clips.peek();
        return clip == null ? rect : rect.intersect(clip);
    }

    /** Registers a widget's rectangle for this frame and returns its state. */
    public State widget(Object id, float x, float y, float w, float h, boolean focusable) {
        this.building.add(new Entry(id, this.clipped(x, y, w, h), focusable));
        boolean hovered = id.equals(this.hot);
        boolean held = this.pointerDown && id.equals(this.active);
        boolean clicked = id.equals(this.clickedNow);
        boolean focused = focusable && id.equals(this.focus);
        return new State(hovered, held && hovered, clicked, focused, focused && this.focusVisible, held,
                id.equals(this.rightClickedNow), clicked && this.doubleClickNow, id.equals(this.pressedNowId));
    }

    /** Swallows the pointer and the wheel over a rectangle, so that nothing drawn before it reacts there. */
    public State block(Object id, float x, float y, float w, float h) {
        this.scroll(id, x, y, w, h);
        return this.widget(id, x, y, w, h, false);
    }

    /** Widgets registered until {@link #popClip} only react inside this rectangle (and the clips around it). */
    public void pushClip(float x, float y, float w, float h) {
        this.clips.push(this.clipped(x, y, w, h));
    }

    public void popClip() {
        this.clips.poll();
    }

    // ------------------------------------------------------------------------------------------------ wheel and drag

    /**
     * Registers a scrollable region and returns the wheel movement for it this frame, in notches (positive: wheel up);
     * 0 when the pointer is elsewhere or another region is on top. {@link #scrollSideways} is the horizontal one.
     */
    public float scroll(Object id, float x, float y, float w, float h) {
        this.scrollBuilding.add(new Entry(id, this.clipped(x, y, w, h), false));
        return id.equals(this.scrollTarget) ? this.scrollY : 0.0F;
    }

    public float scrollSideways(Object id) {
        return id.equals(this.scrollTarget) ? this.scrollX : 0.0F;
    }

    /** The widget holding the pointer says it uses the drag itself, so no scroll view around it may take it over. */
    public void ownDrag(Object id) {
        this.dragOwner = id;
    }

    /**
     * A scroll view takes over a press that started on one of its children, once the pointer has moved far enough: the
     * child is released without a click. Only the region that was on top when the button went down can.
     *
     * @return true while {@code id} holds the press
     */
    public boolean takeDrag(Object id) {
        if (!this.pointerDown || !id.equals(this.pressScrollTarget)) {
            return false;
        }

        if (id.equals(this.active)) {
            return true;
        }

        if (this.dragOwner != null || Math.abs(this.pointerY - this.pressY) < 6.0F) {
            return false;
        }

        this.active = id;
        return true;
    }

    // ------------------------------------------------------------------------------------------------ keyboard

    /** A focused text field calls this every frame: the screen then turns text input on and sends it every key. */
    public void captureText(Object id) {
        this.textOwner = id;
    }

    /** True when the last frame had a focused text field. */
    public boolean isCapturingText() {
        return this.textOwner != null && this.textOwner.equals(this.focus);
    }

    /** The keys pressed (and repeated) since the last frame, for the focused widget {@code id}. */
    public List<KeyEvent> keys(Object id) {
        return id.equals(this.focus) ? this.keysNow : List.of();
    }

    /** The text typed since the last frame, for the focused widget {@code id}. */
    public String typed(Object id) {
        return id.equals(this.focus) ? this.charsNow : "";
    }

    /** Something Escape closes (a dialog, a menu). The last one to call this in a frame is the one Escape reaches. */
    public void escapable(Object id) {
        this.escapeOwner = id;
    }

    /** True on the frame Escape was pressed for {@code id}. */
    public boolean escaped(Object id) {
        return id.equals(this.escapedNow);
    }

    // ------------------------------------------------------------------------------------------------ events

    /** The primary button went down. Returns true when it hit a widget (the event is used up). */
    public boolean mouseDown() {
        return this.mouseDown(false);
    }

    public boolean mouseDown(boolean isDoubleClick) {
        this.pointerDown = true;
        this.pressX = this.pointerX;
        this.pressY = this.pointerY;
        this.active = this.hot;
        this.dragOwner = null;
        this.pressScrollTarget = this.scrollTarget;
        this.pendingPress = this.hot;
        this.doubleClick = isDoubleClick;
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
        this.dragOwner = null;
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

    public boolean rightDown() {
        this.rightActive = this.hot;
        return this.hot != null;
    }

    public boolean rightUp() {
        Object was = this.rightActive;
        this.rightActive = null;
        if (was != null && was.equals(this.hot)) {
            this.pendingRightClick = was;
        }

        return was != null;
    }

    /** The wheel moved. */
    public void addScroll(double horizontal, double vertical) {
        this.pendingScrollX += (float) horizontal;
        this.pendingScrollY += (float) vertical;
    }

    /** A typed character. Returns true when a text field took it. */
    public boolean charTyped(CharacterEvent event) {
        if (!this.isCapturingText()) {
            return false;
        }

        this.pendingChars.append(event.codepointAsString());
        return true;
    }

    /** Escape, Tab, Enter, Space, and everything a focused widget reads. Returns true when the key was used. */
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            if (this.escapeOwner != null) {
                this.pendingEscape = this.escapeOwner;
                return true;
            }

            if (this.isCapturingText()) {
                this.clearFocus();
                return true;
            }

            return false;
        }

        if (event.isCycleFocus()) {
            this.cycleFocus(!event.hasShiftDown());
            return true;
        }

        if (this.focus == null) {
            return false;
        }

        this.pendingKeys.add(event);
        if (this.isCapturingText()) {
            return true;
        }

        if (event.isConfirmation() || event.isSelection()) {
            this.pendingClick = this.focus;
            this.focusVisible = true;
            return true;
        }

        return event.isLeft() || event.isRight() || event.isUp() || event.isDown();
    }

    private void cycleFocus(boolean forward) {
        List<Object> ids = new ArrayList<>();
        for (Entry entry : this.building.isEmpty() ? this.registered : this.building) {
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

    /** Gives {@code id} the keyboard focus (a search field that opens focused). */
    public void focus(Object id) {
        this.focus = id;
        this.focusVisible = false;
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

    /** Pointer movement since the previous frame. */
    public float deltaX() {
        return this.deltaX;
    }

    public float deltaY() {
        return this.deltaY;
    }

    /** Where the primary button last went down. */
    public float pressX() {
        return this.pressX;
    }

    public float pressY() {
        return this.pressY;
    }

    public boolean isPointerDown() {
        return this.pointerDown;
    }
}
