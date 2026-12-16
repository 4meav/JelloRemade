package com.mentalfrostbyte.jello.atlas.ui;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.DoubleConsumer;

/**
 * Where the pointer can act this frame, in board pixels. Widgets add areas as they draw; events go to the topmost (last
 * added) area of the last drawn frame.
 */
public final class Hits {
    /** A drag: called with the pointer on press, on every move, and once more when released. */
    public interface Drag {
        void move(float x, float y);

        default void end(float x, float y) {
        }
    }

    public static final class Area {
        final Object id;
        final float x;
        final float y;
        final float w;
        final float h;
        @Nullable Runnable click;
        @Nullable BiConsumer<Float, Float> rightClick;
        @Nullable Drag drag;
        @Nullable DoubleConsumer scroll;

        private Area(Object id, float x, float y, float w, float h) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public Area click(Runnable action) {
            this.click = action;
            return this;
        }

        public Area rightClick(BiConsumer<Float, Float> action) {
            this.rightClick = action;
            return this;
        }

        public Area drag(Drag action) {
            this.drag = action;
            return this;
        }

        public Area scroll(DoubleConsumer action) {
            this.scroll = action;
            return this;
        }

        boolean contains(float px, float py) {
            return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
        }
    }

    private final List<Area> building = new ArrayList<>();
    private List<Area> current = List.of();
    private float mouseX;
    private float mouseY;
    private @Nullable Object hot;
    private @Nullable Object pressed;
    private @Nullable Drag dragging;

    public void beginFrame(float x, float y) {
        this.mouseX = x;
        this.mouseY = y;
        this.building.clear();
    }

    public void endFrame() {
        this.current = new ArrayList<>(this.building);
        Area top = this.at(this.mouseX, this.mouseY, a -> true);
        this.hot = top == null ? null : top.id;
    }

    public Area add(Object id, float x, float y, float w, float h) {
        Area area = new Area(id, x, y, w, h);
        this.building.add(area);
        return area;
    }

    /** Swallows clicks and the wheel, so nothing under it gets them. */
    public Area block(Object id, float x, float y, float w, float h) {
        return this.add(id, x, y, w, h).click(() -> { }).scroll(d -> { });
    }

    public boolean hover(Object id) {
        return id.equals(this.hot);
    }

    public boolean pressed(Object id) {
        return id.equals(this.pressed);
    }

    public float mouseX() {
        return this.mouseX;
    }

    public float mouseY() {
        return this.mouseY;
    }

    public boolean dragging() {
        return this.dragging != null;
    }

    private @Nullable Area at(float x, float y, java.util.function.Predicate<Area> wanted) {
        for (int i = this.current.size() - 1; i >= 0; i--) {
            Area area = this.current.get(i);
            if (area.contains(x, y)) {
                if (wanted.test(area)) {
                    return area;
                }
                // a plain area above stops the event from falling through
                if (area.click != null || area.drag != null) {
                    return null;
                }
            }
        }
        return null;
    }

    public void press(float x, float y, boolean right) {
        Area area = this.at(x, y, a -> right ? a.rightClick != null : a.click != null || a.drag != null);
        if (right) {
            if (area != null) {
                area.rightClick.accept(x, y);
            }
            return;
        }
        if (area == null) {
            return;
        }
        this.pressed = area.id;
        if (area.drag != null) {
            this.dragging = area.drag;
            this.dragging.move(x, y);
        }
    }

    public void drag(float x, float y) {
        if (this.dragging != null) {
            this.dragging.move(x, y);
        }
    }

    public void release(float x, float y) {
        Object was = this.pressed;
        this.pressed = null;
        if (this.dragging != null) {
            Drag drag = this.dragging;
            this.dragging = null;
            drag.end(x, y);
        }
        if (was != null) {
            Area area = this.at(x, y, a -> a.click != null);
            if (area != null && area.id.equals(was)) {
                area.click.run();
            }
        }
    }

    public boolean scroll(float x, float y, double amount) {
        for (int i = this.current.size() - 1; i >= 0; i--) {
            Area area = this.current.get(i);
            if (area.contains(x, y) && area.scroll != null) {
                area.scroll.accept(amount);
                return true;
            }
        }
        return false;
    }
}
