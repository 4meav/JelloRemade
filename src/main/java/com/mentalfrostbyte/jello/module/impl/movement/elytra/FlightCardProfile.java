package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;

import java.util.List;

/**
 * Part 3 of the E1 Profile card: the side view of the course ahead, laid out in a box of the card. The ground's
 * silhouette from {@link FlightView#profile()} (at most {@link #MAX_COLUMNS} columns, the highest kept in each),
 * unloaded columns to hatch, void columns left empty; the planned line (a climb or drop to the cruise height, level,
 * then a 1 in 8 glide down to the landing spot); you at column 0; the landing mark; the loaded edge.
 */
final class FlightCardProfile {
    static final int MAX_COLUMNS = 64;
    /** The course drawn: blocks of climb per block ahead going up, and the glide down (as on the sky ribbon). */
    static final double CLIMB_SLOPE = 1.0 / 1.5;
    static final double GLIDE_SLOPE = 1.0 / 8.0;
    /** You sit this far in from the left edge, so the dot isn't cut. */
    static final float INSET = 6.0F;

    /** What a column of ground is. */
    enum Kind { GROUND, UNKNOWN, VOID }

    /**
     * @param columnX    x of each column
     * @param groundTop  y of the ground's top in each column (bottom of the box for unknown and void ones)
     * @param kinds      what each column is
     * @param line       the planned line, x and y pairs (drawn solid to {@code edgeX}, dotted past it)
     * @param youX       you
     * @param youY       you
     * @param landingX   the landing mark, or NaN when the spot isn't in the stretch drawn (or none is chosen)
     * @param landingY   the landing mark
     * @param edgeX      where the loaded ground ends, or NaN when it is loaded all the way
     * @param flagX      the target's flag, or NaN when the target is past the stretch drawn
     * @param flagY      the foot of the flag
     */
    record Shape(float[] columnX, float[] groundTop, Kind[] kinds, float[] line, float youX, float youY,
                 float landingX, float landingY, float edgeX, float flagX, float flagY) {
        int columns() {
            return this.columnX.length;
        }
    }

    private FlightCardProfile() {
    }

    /** The shape for {@code v} with you at height {@code y}, in the box {@code (x0, y0, w, h)}. */
    static Shape of(FlightView v, double y, float x0, float y0, float w, float h) {
        List<Integer> ground = columns(v.profile().ground());
        int n = ground.size();
        int groups = v.profile().ground().size();
        // blocks between two columns after reading the profile down
        double step = Math.max(1, v.profile().step()) * (groups <= 1 ? 1.0 : (double) (groups - 1) / Math.max(1, n - 1));
        double span = step * Math.max(1, n - 1);

        // the heights shown
        double lo = y;
        double hi = y;
        for (int g : ground) {
            if (FlightView.known(g)) {
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
            }
        }
        if (FlightView.known(v.cruiseY())) {
            hi = Math.max(hi, v.cruiseY());
        }
        FlightView.Landing landing = v.landing();
        if (landing != null) {
            lo = Math.min(lo, landing.y());
        }
        lo -= 6.0;
        hi += 8.0;
        if (hi - lo < 32.0) {
            double mid = (hi + lo) / 2.0;
            lo = mid - 16.0;
            hi = mid + 16.0;
        }
        double top = hi;
        double scaleY = h / (hi - lo);
        float left = x0 + INSET;
        float width = w - INSET;

        float[] columnX = new float[n];
        float[] groundTop = new float[n];
        Kind[] kinds = new Kind[n];
        int firstUnknown = -1;
        for (int i = 0; i < n; i++) {
            columnX[i] = n == 1 ? left : left + width * i / (n - 1);
            int g = ground.get(i);
            if (g == FlightView.VOID) {
                kinds[i] = Kind.VOID;
                groundTop[i] = y0 + h;
            } else if (g == FlightView.UNKNOWN) {
                kinds[i] = Kind.UNKNOWN;
                groundTop[i] = y0 + h;
                if (firstUnknown < 0) {
                    firstUnknown = i;
                }
            } else {
                kinds[i] = Kind.GROUND;
                groundTop[i] = clamp((float) (y0 + (top - g) * scaleY), y0, y0 + h);
            }
        }

        // the planned line, in blocks ahead and heights, then to the box
        double[] course = course(v, y, span);
        float[] line = new float[course.length];
        double edgeBlocks = firstUnknown < 0 ? Double.NaN : firstUnknown * step;
        for (int i = 0; i < course.length; i += 2) {
            line[i] = span <= 0.0 ? left : (float) (left + width * Math.min(1.0, course[i] / span));
            line[i + 1] = clamp((float) (y0 + (top - course[i + 1]) * scaleY), y0, y0 + h);
        }

        float landingX = Float.NaN;
        float landingY = Float.NaN;
        if (landing != null) {
            double ahead = ahead(v, landing);
            if (ahead >= -step && ahead <= span + step) {
                landingX = span <= 0.0 ? left : (float) (left + width * clamp((float) (ahead / span), 0.0F, 1.0F));
                landingY = clamp((float) (y0 + (top - landing.y()) * scaleY), y0, y0 + h);
            }
        }
        float edgeX = Double.isNaN(edgeBlocks) ? Float.NaN : (float) (left + width * Math.min(1.0, edgeBlocks / Math.max(span, 1.0E-6)));

        // the target's flag: on the landing spot when that is by the target, else on the ground there
        float flagX = Float.NaN;
        float flagY = Float.NaN;
        FlightView.Profile p = v.profile();
        double target = (v.targetX() - p.fromX()) * p.dirX() + (v.targetZ() - p.fromZ()) * p.dirZ();
        if (n > 0 && target > 0.0 && target <= span + step / 2.0) {
            flagX = (float) (left + width * Math.min(1.0, target / Math.max(span, 1.0E-6)));
            int column = (int) Math.min(n - 1, Math.round(target / step));
            flagY = landing != null && Math.hypot(landing.x() + 0.5 - v.targetX(), landing.z() + 0.5 - v.targetZ()) <= 8.0
                    ? landingY : groundTop[column];
            if (Float.isNaN(flagY)) {
                flagY = groundTop[column];
            }
        }
        return new Shape(columnX, groundTop, kinds, line, left, clamp((float) (y0 + (top - y) * scaleY), y0, y0 + h),
                landingX, landingY, edgeX, flagX, flagY);
    }

    /** Blocks along the course from you to the landing spot (where the profile starts and points). */
    static double ahead(FlightView v, FlightView.Landing landing) {
        FlightView.Profile p = v.profile();
        return (landing.x() + 0.5 - p.fromX()) * p.dirX() + (landing.z() + 0.5 - p.fromZ()) * p.dirZ();
    }

    /** {@link #course(FlightView.Phase, int, double, double, double, double)} for the card: along the profile. */
    static double[] course(FlightView v, double y, double span) {
        FlightView.Landing landing = v.landing();
        return course(v.phase(), v.cruiseY(), landing == null ? Double.NaN : ahead(v, landing),
                landing == null ? Double.NaN : landing.y(), y, span);
    }

    /**
     * The planned course as (blocks ahead, height) pairs over {@code span} blocks, shared by the card and the sky
     * ribbon: to the cruise height (a climb at {@link #CLIMB_SLOPE} while taking off or climbing, else at
     * {@link #GLIDE_SLOPE} either way), level, then down to the landing spot over the last
     * stretch at {@link #GLIDE_SLOPE}; while descending or landing, straight for the spot. Without a cruise height yet:
     * level at your height. Worked out for the drawing, not flown.
     *
     * @param landAhead blocks ahead to the landing spot, NaN when none is chosen
     * @param landY     the landing spot's feet y
     * @param y         your feet y
     */
    static double[] course(FlightView.Phase phase, int cruiseY, double landAhead, double landY, double y, double span) {
        boolean landing = !Double.isNaN(landAhead);
        boolean landsHere = landing && landAhead <= span + 1.0E-6 && landAhead > 0.0;
        boolean down = phase == FlightView.Phase.DESCEND || phase == FlightView.Phase.LAND;
        if (down && landing) {
            if (landsHere) {
                return new double[]{0.0, y, landAhead, landY};
            }
            // the spot is past the stretch drawn: gliding towards it
            return new double[]{0.0, y, span, Math.max(landY, y - span * GLIDE_SLOPE)};
        }
        if (!FlightView.known(cruiseY)) {
            return landsHere ? new double[]{0.0, y, landAhead, landY} : new double[]{0.0, y, span, y};
        }
        double cruise = cruiseY;
        double end = landsHere ? landAhead : span;
        // taking off climbs steeply on rockets; otherwise back to the cruise height as gently as the glide
        double up = phase == FlightView.Phase.TAKE_OFF || phase == FlightView.Phase.CLIMB ? CLIMB_SLOPE : GLIDE_SLOPE;
        double reach = Math.min(end, Math.abs(cruise - y) / (cruise > y ? up : GLIDE_SLOPE));
        double atReach = cruise > y ? Math.min(cruise, y + reach * up) : Math.max(cruise, y - reach * GLIDE_SLOPE);
        if (!landsHere) {
            return reach >= span || reach <= 0.0 ? new double[]{0.0, y, span, reach <= 0.0 ? cruise : atReach}
                    : new double[]{0.0, y, reach, cruise, span, cruise};
        }
        double glideStart = landAhead - (cruise - landY) / GLIDE_SLOPE;
        if (glideStart <= reach) {
            // too close to level out: from the climb straight down to the spot
            return reach <= 0.0 || reach >= landAhead ? new double[]{0.0, y, landAhead, landY}
                    : new double[]{0.0, y, reach, atReach, landAhead, landY};
        }
        return reach <= 0.0 ? new double[]{0.0, y, glideStart, cruise, landAhead, landY}
                : new double[]{0.0, y, reach, cruise, glideStart, cruise, landAhead, landY};
    }

    /** The profile read down to at most {@link #MAX_COLUMNS}, keeping the highest known ground in each column. */
    static List<Integer> columns(List<Integer> ground) {
        int n = ground.size();
        if (n <= MAX_COLUMNS) {
            return ground;
        }
        Integer[] out = new Integer[MAX_COLUMNS];
        for (int c = 0; c < MAX_COLUMNS; c++) {
            int from = (int) ((long) c * n / MAX_COLUMNS);
            int to = (int) ((long) (c + 1) * n / MAX_COLUMNS);
            int best = FlightView.UNKNOWN;
            boolean anyVoid = false;
            for (int i = from; i < Math.max(to, from + 1); i++) {
                int g = ground.get(i);
                if (FlightView.known(g)) {
                    best = best == FlightView.UNKNOWN ? g : Math.max(best, g);
                } else if (g == FlightView.VOID) {
                    anyVoid = true;
                }
            }
            out[c] = best != FlightView.UNKNOWN ? best : anyVoid ? FlightView.VOID : FlightView.UNKNOWN;
        }
        return List.of(out);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
