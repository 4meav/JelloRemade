package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;

/**
 * Pan and zoom for a top-down map, independent of any widget: a centre in world blocks, a zoom in "chunk radius"
 * (W2's MapFrame unit, 3..33) on a spring, inertial panning after a drag, zoom that keeps the point under the cursor
 * still, and spring "fly to" moves. Screen offsets are pixels from the view's centre; +x is world +X, +y world +Z.
 * <p>
 * Call {@link #update(float)} once a frame with the view's size before reading positions.
 */
public final class MapView {
    public static final float MIN_ZOOM = 3.0F;
    public static final float MAX_ZOOM = 33.0F;
    /** Per second: the fraction of fling speed kept (e-folding ~0.28 s, so a fling glides about a third of a second). */
    private static final double FRICTION = 3.6;

    private double targetX;
    private double targetZ;
    private final Spring flyX = new Spring(0, Spring.SOFT_OMEGA);
    private final Spring flyZ = new Spring(0, Spring.SOFT_OMEGA);
    private final Spring zoom;
    private float lastZoom;
    private float viewSize = 1;

    private boolean dragging;
    private double velX;
    private double velZ;
    private long lastMillis = SigmaClock.millis();

    private boolean anchored;
    private float anchorX;
    private float anchorY;

    public MapView(double x, double z, float zoom) {
        this.targetX = x;
        this.targetZ = z;
        this.zoom = new Spring(clampZoom(zoom), Spring.DEFAULT_OMEGA);
        this.lastZoom = clampZoom(zoom);
    }

    private static float clampZoom(float z) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }

    // ---- reading ----

    public double centerX() {
        return this.targetX + this.flyX.get();
    }

    public double centerZ() {
        return this.targetZ + this.flyZ.get();
    }

    public float zoom() {
        return this.zoom.get();
    }

    public float targetZoom() {
        return this.zoom.target();
    }

    /** Pixels per block at the current zoom; {@code size} is the view's larger side, as MapFrame measures it. */
    public float pixelsPerBlock() {
        return pixelsPerBlock(this.viewSize, this.zoom.get());
    }

    public static float pixelsPerBlock(float size, float zoom) {
        return size / ((zoom - 1.0F) * 2.0F * 16.0F);
    }

    public float screenX(double worldX) {
        return (float) ((worldX - this.centerX()) * this.pixelsPerBlock());
    }

    public float screenY(double worldZ) {
        return (float) ((worldZ - this.centerZ()) * this.pixelsPerBlock());
    }

    public double worldX(float screenX) {
        return this.centerX() + screenX / this.pixelsPerBlock();
    }

    public double worldZ(float screenY) {
        return this.centerZ() + screenY / this.pixelsPerBlock();
    }

    public boolean moving() {
        return this.dragging || Math.abs(this.velX) + Math.abs(this.velZ) > 0.5 || !this.zoom.settled() || !this.flyX.settled() || !this.flyZ.settled();
    }

    // ---- input ----

    /** Starts a drag: stops any glide or flight where it is. */
    public void grab() {
        this.settleFlight();
        this.dragging = true;
        this.velX = this.velZ = 0;
    }

    /** Drag by a mouse delta in pixels; tracks the fling speed. */
    public void drag(float dxPixels, float dyPixels) {
        double ppb = this.pixelsPerBlock();
        double bx = -dxPixels / ppb, bz = -dyPixels / ppb;
        this.targetX += bx;
        this.targetZ += bz;
        double dt = Math.max(1e-3, Math.min(0.1, (SigmaClock.millis() - this.lastMillis) / 1e3));
        // a short moving average of the drag speed, in blocks per second
        this.velX = this.velX * 0.6 + bx / dt * 0.4;
        this.velZ = this.velZ * 0.6 + bz / dt * 0.4;
    }

    /** Ends a drag; the map glides on with the drag's speed. */
    public void release() {
        this.dragging = false;
    }

    /**
     * Zooms by {@code steps} wheel notches (positive in) keeping the point at {@code (sx, sy)} pixels from the centre
     * still while the zoom animates.
     */
    public void zoomAt(float steps, float sx, float sy) {
        this.zoomTo(this.zoom.target() * (float) Math.pow(0.82, steps), sx, sy);
    }

    public void zoomTo(float zoom, float sx, float sy) {
        this.zoom.target(clampZoom(zoom));
        this.anchored = true;
        this.anchorX = sx;
        this.anchorY = sy;
    }

    /** Flies the centre to a world point on a spring. */
    public void flyTo(double x, double z) {
        double cx = this.centerX(), cz = this.centerZ();
        this.velX = this.velZ = 0;
        this.targetX = x;
        this.targetZ = z;
        this.flyX.snap((float) (cx - x)).target(0);
        this.flyZ.snap((float) (cz - z)).target(0);
    }

    /** Jumps there with no motion. */
    public void jumpTo(double x, double z) {
        this.targetX = x;
        this.targetZ = z;
        this.flyX.snap(0);
        this.flyZ.snap(0);
        this.velX = this.velZ = 0;
    }

    private void settleFlight() {
        this.targetX = this.centerX();
        this.targetZ = this.centerZ();
        this.flyX.snap(0);
        this.flyZ.snap(0);
    }

    // ---- frame ----

    /** Advances the glide and the cursor-anchored zoom; {@code size} is the view's larger side in pixels. */
    public void update(float size) {
        long now = SigmaClock.millis();
        double dt = Math.max(0, Math.min(0.1, (now - this.lastMillis) / 1e3));
        this.lastMillis = now;
        this.viewSize = Math.max(1, size);

        if (!this.dragging && (this.velX != 0 || this.velZ != 0)) {
            this.targetX += this.velX * dt;
            this.targetZ += this.velZ * dt;
            double keep = Math.exp(-FRICTION * dt);
            this.velX *= keep;
            this.velZ *= keep;
            if (Math.abs(this.velX) + Math.abs(this.velZ) < 0.5) {
                this.velX = this.velZ = 0;
            }
        }

        float z = this.zoom.get();
        if (this.anchored && z != this.lastZoom) {
            // keep the world point under the anchor where it was: before = c + a/ppbOld, after = c' + a/ppbNew
            float before = pixelsPerBlock(this.viewSize, this.lastZoom), after = pixelsPerBlock(this.viewSize, z);
            this.targetX += this.anchorX / before - this.anchorX / after;
            this.targetZ += this.anchorY / before - this.anchorY / after;
        }
        if (this.zoom.settled()) {
            this.anchored = false;
        }
        this.lastZoom = z;
    }
}
