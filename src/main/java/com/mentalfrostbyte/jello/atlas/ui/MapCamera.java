package com.mentalfrostbyte.jello.atlas.ui;

/** Where the flat map looks: a world centre and a zoom in board pixels per block, easing to their targets. */
public final class MapCamera {
    public static final double MIN_ZOOM = 0.2;
    public static final double MAX_ZOOM = 8;

    public double x;
    public double z;
    public double zoom = 2;
    private double targetX;
    private double targetZ;
    private double targetZoom = 2;
    private long last;

    public void jump(double x, double z) {
        this.x = this.targetX = x;
        this.z = this.targetZ = z;
    }

    public void jumpZoom(double zoom) {
        this.zoom = this.targetZoom = clamp(zoom);
    }

    public void center(double x, double z) {
        this.targetX = x;
        this.targetZ = z;
    }

    public void pan(double blocksX, double blocksZ) {
        this.jump(this.x + blocksX, this.z + blocksZ);
    }

    /** Zooms by {@code factor} keeping the block under the offset (from the pane's centre) where it is. */
    public void zoomAt(double factor, double offsetX, double offsetY) {
        double next = clamp(this.targetZoom * factor);
        double worldX = this.targetX + offsetX / this.targetZoom;
        double worldZ = this.targetZ + offsetY / this.targetZoom;
        this.targetZoom = next;
        this.targetX = worldX - offsetX / next;
        this.targetZ = worldZ - offsetY / next;
    }

    private static double clamp(double zoom) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
    }

    public double targetZoom() {
        return this.targetZoom;
    }

    public void update() {
        long now = System.nanoTime();
        double dt = this.last == 0 ? 1 : Math.min(0.1, (now - this.last) / 1.0E9);
        this.last = now;
        double t = 1 - Math.exp(-dt * 16);
        this.x += (this.targetX - this.x) * t;
        this.z += (this.targetZ - this.z) * t;
        this.zoom *= Math.pow(this.targetZoom / this.zoom, t);
    }
}
