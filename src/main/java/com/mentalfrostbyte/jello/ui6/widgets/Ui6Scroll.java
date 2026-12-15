package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;

/**
 * A vertical scroll area: wheel, drag (with a fling) and a thin scrollbar. Keep one per area ({@link #of}); each frame
 * call {@link #begin}, draw the content at {@code y - offset}, then {@link #end}. Content outside the area is clipped, and
 * cannot be clicked.
 */
public final class Ui6Scroll {
    private static final float WHEEL_STEP = 48.0F;

    private float offset;
    private float target;
    private float velocity;
    private boolean dragging;
    private float grab;
    private float max;
    private float contentHeight;
    private float x;
    private float y;
    private float w;
    private float h;
    private Object id = "";
    private long lastMoved;

    /** The scroll state kept for {@code id} in this screen. */
    public static Ui6Scroll of(Ui6Context ui, Object id) {
        return ui.state(new Key(id), Ui6Scroll::new);
    }

    private record Key(Object id) {
    }

    private record Area(Object id) {
    }

    private record Bar(Object id) {
    }

    /** @return the offset to subtract from the content's y */
    public float begin(Ui6Context ui, Object id, float x, float y, float w, float h, float contentHeight) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.contentHeight = contentHeight;
        this.max = Math.max(0.0F, contentHeight - h);

        Area area = new Area(id);
        Ui6Input.State background = ui.input.widget(area, x, y, w, h, false);
        float wheel = ui.input.scroll(area, x, y, w, h);
        boolean drag = this.max > 0.0F && (ui.input.takeDrag(area) || background.held());
        float dt = ui.seconds();
        if (wheel != 0.0F) {
            this.target -= wheel * WHEEL_STEP;
            this.velocity = 0.0F;
            this.lastMoved = ui.millis();
        }

        if (drag) {
            this.target -= ui.input.deltaY();
            this.velocity = dt > 0.0F ? -ui.input.deltaY() / dt : 0.0F;
            this.lastMoved = ui.millis();
        } else if (this.velocity != 0.0F) {
            this.target += this.velocity * dt;
            this.velocity *= (float) Math.exp(-5.0 * dt);
            if (Math.abs(this.velocity) < 8.0F) {
                this.velocity = 0.0F;
            } else {
                this.lastMoved = ui.millis();
            }
        }

        this.dragging = drag;
        this.target = Math.max(0.0F, Math.min(this.max, this.target));
        this.offset += (this.target - this.offset) * (drag || dt == 0.0F ? 1.0F : (float) (1.0 - Math.exp(-22.0 * dt)));
        if (Math.abs(this.target - this.offset) < 0.25F) {
            this.offset = this.target;
        }

        ui.input.pushClip(x, y, w, h);
        Ui6Canvas c = ui.canvas();
        c.push();
        c.clip(x, y, w, h);
        return this.offset;
    }

    public void end(Ui6Context ui) {
        Ui6Canvas c = ui.canvas();
        c.pop();
        ui.input.popClip();
        if (this.max <= 0.0F) {
            return;
        }

        float length = Math.max(28.0F, this.h * this.h / this.contentHeight);
        float travel = this.h - length - 4.0F;
        float top = this.y + 2.0F + travel * (this.offset / this.max);
        Bar bar = new Bar(this.id);
        Ui6Input.State state = ui.input.widget(bar, this.x + this.w - 10.0F, this.y, 10.0F, this.h, false);
        if (state.pressedNow()) {
            float py = ui.input.pressY();
            this.grab = py >= top && py <= top + length ? py - top : length * 0.5F;
        }

        if (state.held() || state.pressedNow()) {
            ui.input.ownDrag(bar);
            this.target = Math.max(0.0F, Math.min(this.max, (ui.input.pointerY() - this.grab - this.y - 2.0F) / Math.max(1.0F, travel) * this.max));
            this.offset = this.target;
            this.velocity = 0.0F;
        }

        boolean near = state.hovered() || state.held() || this.dragging || ui.millis() - this.lastMoved < 900L;
        float show = ui.anim.value01(bar, 0, near ? 1.0F : 0.0F, com.mentalfrostbyte.jello.ui6.Ui6Tokens.spring("gentle"));
        if (show > 0.01F) {
            float width = com.mentalfrostbyte.jello.ui6.Ui6Tokens.size(state.hovered() || state.held() ? "scrollbarHover" : "scrollbar");
            c.roundRect(this.x + this.w - width - 2.0F, top, width, length, width * 0.5F,
                    Ui6Color.mulAlpha(ui.palette().faint(), 0.75F * show));
        }
    }

    public float offset() {
        return this.offset;
    }

    /** Scrolls smoothly so that {@code contentY} is at the top. */
    public void scrollTo(float contentY) {
        this.target = Math.max(0.0F, contentY);
        this.velocity = 0.0F;
    }

    /** Scrolls only as far as needed to show {@code top} to {@code bottom} of the content. */
    public void reveal(float top, float bottom) {
        if (top < this.target) {
            this.scrollTo(top);
        } else if (bottom > this.target + this.h) {
            this.scrollTo(bottom - this.h);
        }
    }

    /** True at the end of the content (a chat that should follow new messages). */
    public boolean atBottom() {
        return this.target >= this.max - 1.0F;
    }
}
