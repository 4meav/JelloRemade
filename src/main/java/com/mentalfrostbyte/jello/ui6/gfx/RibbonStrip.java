package com.mentalfrostbyte.jello.ui6.gfx;

import java.util.Arrays;

/**
 * A ribbon drawn on {@link Ui6World}: one strip along a line of points, either turned to face the camera (Elytra
 * Autopilot's sky ribbon, Jello AI's ground Ribbon) or lying flat with up as its normal (the Ribbon's shadow on the
 * ground). Both ribbons draw their strips with it.
 *
 * <p>Points are camera-relative, each with its own alpha: callers fold their fades and pulses into it. What runs across
 * the strip is a {@link Profile}: rows at offsets from the middle, each with a colour, so one strip can have soft edges
 * and a light core, or be one solid colour. A glow is the same points drawn again with a wider, additive profile.
 *
 * <p>Reuse one instance: {@link #clear()} keeps its arrays, so a frame allocates nothing once they are big enough.
 */
public final class RibbonStrip {
    /** Which way the strip's face points. */
    public enum Facing {
        /** Across the strip is perpendicular to the line and to the view: it always shows its full width. */
        CAMERA,
        /** Across the strip is level and perpendicular to the line: it lies on the ground. */
        UP
    }

    /**
     * What runs across the strip.
     *
     * @param across   the rows' offsets from the middle, in half widths, from one edge to the other
     * @param colors   each row's colour, alpha included; per-point alpha scales it
     * @param additive adds to what is behind instead of covering it (glows)
     */
    public record Profile(double[] across, int[] colors, boolean additive) {
        public Profile {
            if (across.length < 2 || across.length != colors.length) {
                throw new IllegalArgumentException("a profile needs two rows or more, one colour each");
            }
        }

        /** One colour from edge to edge. */
        public static Profile solid(int color, boolean additive) {
            return new Profile(new double[]{-1.0, 1.0}, new int[]{color, color}, additive);
        }

        /** Soft edges: clear at the rims, {@code edge} at {@code shoulder} half widths in, {@code core} in the middle. */
        public static Profile soft(int edge, int core, double shoulder) {
            int rim = edge & 0xFFFFFF;
            return new Profile(new double[]{-1.0, -shoulder, 0.0, shoulder, 1.0}, new int[]{rim, edge, core, edge, rim}, false);
        }

        /** A glow: {@code color} in the middle fading to clear at the edges, added on. */
        public static Profile glow(int color) {
            int rim = color & 0xFFFFFF;
            return new Profile(new double[]{-1.0, 0.0, 1.0}, new int[]{rim, color, rim}, true);
        }
    }

    private double[] x = new double[64];
    private double[] y = new double[64];
    private double[] z = new double[64];
    private float[] alpha = new float[64];
    double[] ax = new double[64];
    double[] ay = new double[64];
    double[] az = new double[64];
    private int n;
    private Facing prepared;

    /** Empties the strip and keeps its arrays. */
    public RibbonStrip clear() {
        this.n = 0;
        this.prepared = null;
        return this;
    }

    /** Adds a camera-relative point with its alpha (0 to 1). */
    public RibbonStrip add(double px, double py, double pz, float a) {
        if (this.n == this.x.length) {
            int size = this.n * 2;
            this.x = Arrays.copyOf(this.x, size);
            this.y = Arrays.copyOf(this.y, size);
            this.z = Arrays.copyOf(this.z, size);
            this.alpha = Arrays.copyOf(this.alpha, size);
            this.ax = Arrays.copyOf(this.ax, size);
            this.ay = Arrays.copyOf(this.ay, size);
            this.az = Arrays.copyOf(this.az, size);
        }

        this.x[this.n] = px;
        this.y[this.n] = py;
        this.z[this.n] = pz;
        this.alpha[this.n] = a;
        this.n++;
        this.prepared = null;
        return this;
    }

    public int size() {
        return this.n;
    }

    /** Draws the strip {@code half} wide each side of the line with {@code profile}; nothing under two points. */
    public void draw(Ui6World w, double half, Facing facing, Profile profile) {
        if (this.n < 2) {
            return;
        }

        this.prepare(facing);
        double[] across = profile.across();
        int[] colors = profile.colors();
        w.additive(profile.additive());
        for (int lane = 0; lane + 1 < across.length; lane++) {
            w.start(Ui6World.Mode.TRIANGLE_STRIP);
            for (int i = 0; i < this.n; i++) {
                for (int row = lane; row <= lane + 1; row++) {
                    double k = across[row] * half;
                    w.vertex(this.x[i] + this.ax[i] * k, this.y[i] + this.ay[i] * k, this.z[i] + this.az[i] * k,
                            scale(colors[row], this.alpha[i]));
                }
            }

            w.end();
        }

        w.additive(false);
    }

    /** The unit vector across the strip at each point, worked out once per facing. */
    void prepare(Facing facing) {
        if (this.prepared == facing) {
            return;
        }

        for (int i = 0; i < this.n; i++) {
            int a = Math.max(0, i - 1);
            int b = Math.min(this.n - 1, i + 1);
            double tx = this.x[b] - this.x[a];
            double ty = this.y[b] - this.y[a];
            double tz = this.z[b] - this.z[a];
            double cx;
            double cy;
            double cz;
            if (facing == Facing.CAMERA) {
                // the line's direction × the view (the point itself, the camera being at 0)
                cx = ty * this.z[i] - tz * this.y[i];
                cy = tz * this.x[i] - tx * this.z[i];
                cz = tx * this.y[i] - ty * this.x[i];
            } else {
                cx = -tz;
                cy = 0.0;
                cz = tx;
            }

            double length = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (length < 1.0E-6) {
                // looking straight along it, or a vertical line: across on the level
                cx = -tz;
                cy = 0.0;
                cz = tx;
                length = Math.sqrt(cx * cx + cz * cz);
                if (length < 1.0E-6) {
                    cx = 1.0;
                    cz = 0.0;
                    length = 1.0;
                }
            }

            this.ax[i] = cx / length;
            this.ay[i] = cy / length;
            this.az[i] = cz / length;
        }

        this.prepared = facing;
    }

    /** {@code color} with its alpha scaled by {@code a}. */
    static int scale(int color, float a) {
        int alpha = Math.round((color >>> 24) * Math.max(0.0F, Math.min(1.0F, a)));
        return alpha << 24 | color & 0xFFFFFF;
    }
}
