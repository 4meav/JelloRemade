package com.mentalfrostbyte.jello.ui6.layout;

/** A rectangle in the units the UI is drawn in. */
public record Ui6Rect(float x, float y, float w, float h) {
    public float right() {
        return this.x + this.w;
    }

    public float bottom() {
        return this.y + this.h;
    }

    public float centerX() {
        return this.x + this.w * 0.5F;
    }

    public float centerY() {
        return this.y + this.h * 0.5F;
    }

    public boolean contains(float px, float py) {
        return px >= this.x && py >= this.y && px < this.right() && py < this.bottom();
    }

    /** Shrunk by {@code d} on every side. */
    public Ui6Rect inset(float d) {
        return new Ui6Rect(this.x + d, this.y + d, Math.max(0.0F, this.w - 2.0F * d), Math.max(0.0F, this.h - 2.0F * d));
    }

    /** The part both cover (empty, with zero size, when they do not overlap). */
    public Ui6Rect intersect(Ui6Rect other) {
        float x0 = Math.max(this.x, other.x);
        float y0 = Math.max(this.y, other.y);
        return new Ui6Rect(x0, y0, Math.max(0.0F, Math.min(this.right(), other.right()) - x0),
                Math.max(0.0F, Math.min(this.bottom(), other.bottom()) - y0));
    }
}
