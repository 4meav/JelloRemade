package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;

import java.util.ArrayList;
import java.util.List;

/**
 * About where a trip's rockets go off ({@link FlightView.RoughRocketPoint}), from {@link TripEstimate}'s numbers: the
 * climb's rockets at the start, one a 30-block climb ({@link #CLIMB_RUN} apart at the climb's 1 in 1.5), then about one
 * every {@link #CRUISE_RUN} blocks of cruise (the glide loses 30 blocks of height in 300, a rocket wins them back), none
 * on the glide down to the spot. As many points as the count. Rough on purpose: the pilot fires as it goes.
 */
final class RoughRockets {
    /** Blocks flown between two climb rockets: a rocket's gain at the climb's slope. */
    static final double CLIMB_RUN = TripEstimate.ROCKET_GAIN / FlightCardProfile.CLIMB_SLOPE;
    /** Blocks of cruise one rocket's gain lasts. */
    static final double CRUISE_RUN = TripEstimate.ROCKET_GAIN * TripEstimate.GLIDE_RATIO;
    /** A new cruise height this far from the one the points were laid out for lays them out again. */
    static final int REPLAN_HEIGHT = (int) (TripEstimate.ROCKET_GAIN / 2.0);

    private RoughRockets() {
    }

    /**
     * {@code count} points on the straight line from {@code (x, z)} to {@code (toX, toZ)}, nearest first.
     *
     * @param cruiseY    the height it climbs to (the height now when it doesn't climb)
     * @param landY      the landing ground (feet), or {@link TerrainView#UNKNOWN} (taken as 64, as the count does)
     * @param fromGround taking off: the first rocket goes off at the start even with little to climb
     */
    static List<FlightView.RoughRocketPoint> layout(double x, double y, double z, double toX, double toZ, double cruiseY,
                                                    int landY, int count, boolean fromGround) {
        if (count <= 0) {
            return List.of();
        }
        double distance = Math.hypot(toX - x, toZ - z);
        double ux = distance < 1.0E-6 ? 0.0 : (toX - x) / distance;
        double uz = distance < 1.0E-6 ? 0.0 : (toZ - z) / distance;
        double climb = Math.max(0.0, cruiseY - y);
        int climbRockets = (int) Math.round(climb / TripEstimate.ROCKET_GAIN);
        if (fromGround) {
            climbRockets = Math.max(climbRockets, 1);
        }
        climbRockets = Math.min(climbRockets, count);
        double climbEnd = Math.min(distance, climb / FlightCardProfile.CLIMB_SLOPE);
        double land = TerrainView.known(landY) ? landY : 64.0;
        double cruiseEnd = Math.max(climbEnd, distance - Math.max(0.0, cruiseY - land) / FlightCardProfile.GLIDE_SLOPE);

        List<FlightView.RoughRocketPoint> points = new ArrayList<>(count);
        for (int i = 0; i < climbRockets; i++) {
            points.add(at(x, z, ux, uz, Math.min(climbEnd, i * CLIMB_RUN)));
        }
        int cruiseRockets = count - climbRockets;
        double stretch = cruiseEnd - climbEnd;
        for (int j = 1; j <= cruiseRockets; j++) {
            // one every 300 blocks; when the cruise is too short for that, spread evenly over it
            double along = cruiseRockets * CRUISE_RUN <= stretch ? climbEnd + j * CRUISE_RUN
                    : climbEnd + stretch * (j - 0.5) / cruiseRockets;
            points.add(at(x, z, ux, uz, along));
        }
        return points;
    }

    private static FlightView.RoughRocketPoint at(double x, double z, double ux, double uz, double along) {
        return new FlightView.RoughRocketPoint(x + ux * along, z + uz * along, along);
    }

    /**
     * One flight's points: laid out when the flight replans (a new destination, a new cruise height, climb to cruise to
     * descent, or the count drifting away from them), kept in place between so the marks don't slide along with you,
     * and the ones passed dropped.
     */
    static final class Tracker {
        private List<FlightView.RoughRocketPoint> points = List.of();
        private int stage = -1;
        private double toX = Double.NaN;
        private double toZ = Double.NaN;
        private double cruiseY = Double.NaN;

        /**
         * The points as the view shows them now, {@code along} measured from {@code (x, z)}.
         *
         * @param cruiseY the height it climbs to (the height now when it doesn't climb)
         * @param count   the view's rocket count
         */
        List<FlightView.RoughRocketPoint> update(FlightView.Phase phase, double x, double y, double z, double toX, double toZ,
                                                 double cruiseY, int landY, int count) {
            int stage = stage(phase);
            double distance = Math.hypot(toX - x, toZ - z);
            double ux = distance < 1.0E-6 ? 0.0 : (toX - x) / distance;
            double uz = distance < 1.0E-6 ? 0.0 : (toZ - z) / distance;
            List<FlightView.RoughRocketPoint> ahead = new ArrayList<>(this.points.size());
            for (FlightView.RoughRocketPoint p : this.points) {
                double along = (p.x() - x) * ux + (p.z() - z) * uz;
                if (along >= 0.0) {
                    ahead.add(new FlightView.RoughRocketPoint(p.x(), p.z(), along));
                }
            }
            boolean replan = stage != this.stage || Math.abs(toX - this.toX) > 1.0 || Math.abs(toZ - this.toZ) > 1.0
                    || !(Math.abs(cruiseY - this.cruiseY) < REPLAN_HEIGHT)
                    || Math.abs(ahead.size() - count) >= 2 || ahead.isEmpty() != (count <= 0);
            if (replan) {
                this.stage = stage;
                this.toX = toX;
                this.toZ = toZ;
                this.cruiseY = cruiseY;
                ahead = layout(x, y, z, toX, toZ, cruiseY, landY, count, phase == FlightView.Phase.TAKE_OFF);
            }
            this.points = ahead;
            return ahead;
        }

        /** Climbing, cruising (holding too), or on the way down. */
        private static int stage(FlightView.Phase phase) {
            return switch (phase) {
                case IDLE, TAKE_OFF, CLIMB -> 0;
                case CRUISE, HOLD -> 1;
                case DESCEND, LAND -> 2;
            };
        }
    }
}
