package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the {@link FlightView} snapshot from the pilot, once a tick (the module keeps it for every frame to read), and
 * the {@link FlightEstimate} for a place before take-off.
 */
final class FlightViews {
    /** The ground profile's spacing and reach: the cruise planner's own look-ahead. */
    static final int PROFILE_STEP = CruisePlanner.STEP;
    static final int PROFILE_REACH = CruisePlanner.LOOK_AHEAD;

    private FlightViews() {
    }

    /**
     * The flight as it stands after this tick's {@link FlightPilot#tick}; {@link FlightView#NONE} once it is done.
     *
     * @param rockets       safe rockets on the player
     * @param rocketsKept   the Keep spare setting
     * @param elytraSeconds gliding seconds the worn elytra has left (the pilot's own count)
     * @param rough         this flight's rough rocket points, kept from tick to tick
     */
    static FlightView of(FlightPilot pilot, TerrainView terrain, double x, double y, double z, String label, int rockets,
                         int rocketsKept, int elytraSeconds, RoughRockets.Tracker rough) {
        FlightView.Phase phase = phase(pilot.phase());
        if (phase == FlightView.Phase.IDLE) {
            return FlightView.NONE;
        }
        double toX = pilot.destX();
        double toZ = pilot.destZ();
        double left = Math.hypot(toX - x, toZ - z);

        LandingFinder.Spot spot = pilot.spot();
        FlightView.Landing landing = spot == null ? null : new FlightView.Landing(spot.x(), spot.y(), spot.z(),
                spot.surface() == TerrainView.Surface.WATER, pilot.spotProvisional(terrain));
        FlightPilot.Course c = pilot.course();
        FlightView.Course course = new FlightView.Course(shape(c.shape()), toX, toZ, c.centreX(), c.centreZ(), c.radius());

        CruisePlanner.Plan plan = pilot.plan();
        int cruiseY = plan == null ? FlightView.UNKNOWN : plan.targetY();
        int highest = plan == null ? FlightView.UNKNOWN : height(plan.highest());
        int loaded = plan == null ? 0 : plan.loadedAhead();

        int landY = pilot.landY(terrain);
        int eta;
        int rocketsNeeded;
        int elytraNeeded;
        double climbTo = y;
        if (phase == FlightView.Phase.LAND) {
            eta = TripEstimate.secondsToLand(TerrainView.known(landY) ? y - landY : y - 64.0);
            rocketsNeeded = 0;
            elytraNeeded = eta;
        } else {
            boolean rising = phase != FlightView.Phase.DESCEND && plan != null;
            climbTo = rising ? Math.max(y, cruiseY) : y;
            TripEstimate trip = TripEstimate.of(left, y, climbTo, landY);
            eta = trip.seconds();
            // the glide down to the spot sheds height on purpose: no rockets on it
            rocketsNeeded = phase == FlightView.Phase.DESCEND ? 0 : trip.rockets();
            elytraNeeded = trip.usesNeeded();
        }
        List<FlightView.RoughRocketPoint> roughPoints = rough.update(phase, x, y, z, toX, toZ, climbTo, landY, rocketsNeeded);
        return new FlightView(phase, note(pilot.note()), pilot.targetX(), pilot.targetZ(), label, landing, course, cruiseY,
                highest, loaded, profile(terrain, x, z, toX, toZ), left, eta, rockets, rocketsKept, rocketsNeeded,
                elytraSeconds, elytraNeeded, roughPoints);
    }

    /**
     * The trip to {@code (toX, toZ)} from the player at {@code (x, y, z)}, before take-off: cruising
     * {@code cruiseHeight} above the highest ground loaded along the way, landing on the place's ground (or
     * {@code knownY} when its chunk isn't loaded), with {@link TripEstimate}'s numbers.
     *
     * @param knownY        the place's height when the caller knows it, else {@link FlightView#UNKNOWN}
     * @param elytraSeconds gliding seconds left, a spare it will swap in included
     * @param refusal       why it wouldn't take off now, or null
     */
    static FlightEstimate estimate(TerrainView terrain, double x, double y, double z, double toX, double toZ, int knownY,
                                   int cruiseHeight, int rockets, int rocketsKept, int elytraSeconds, @Nullable String refusal) {
        double distance = Math.hypot(toX - x, toZ - z);
        int step = Math.max(PROFILE_STEP, (int) Math.ceil(distance / (FlightEstimate.PROFILE_COLUMNS - 1)));
        FlightView.Profile profile = profile(terrain, x, z, toX, toZ, step, distance);
        int highest = FlightView.UNKNOWN;
        for (int ground : profile.ground()) {
            if (FlightView.known(ground)) {
                highest = Math.max(highest, ground);
            }
        }
        int cruiseY = highest == FlightView.UNKNOWN ? (int) Math.floor(y) : highest + cruiseHeight;
        int landY = terrain.ground((int) Math.floor(toX), (int) Math.floor(toZ));
        if (!TerrainView.known(landY)) {
            landY = FlightView.known(knownY) ? knownY : TerrainView.UNKNOWN;
        }
        TripEstimate trip = TripEstimate.of(distance, y, cruiseY, landY);
        return new FlightEstimate(true, refusal, distance, trip.seconds(), cruiseY, rockets, rocketsKept, trip.rockets(),
                elytraSeconds, trip.usesNeeded(), profile,
                RoughRockets.layout(x, y, z, toX, toZ, Math.max(y, cruiseY), landY, trip.rockets(), true));
    }

    /** The ground every {@link #PROFILE_STEP} blocks from {@code (x, z)} towards {@code (toX, toZ)}, up to the look-ahead. */
    static FlightView.Profile profile(TerrainView terrain, double x, double z, double toX, double toZ) {
        return profile(terrain, x, z, toX, toZ, PROFILE_STEP, PROFILE_REACH);
    }

    /** The ground every {@code step} blocks from {@code (x, z)} towards {@code (toX, toZ)}, for up to {@code reach}. */
    private static FlightView.Profile profile(TerrainView terrain, double x, double z, double toX, double toZ, int step, double reach) {
        double dx = toX - x;
        double dz = toZ - z;
        double distance = Math.hypot(dx, dz);
        if (distance < 1.0E-6) {
            return new FlightView.Profile(x, z, 0.0, 0.0, step, List.of(ground(terrain, x, z)));
        }
        double ux = dx / distance;
        double uz = dz / distance;
        int samples = (int) (Math.min(distance, reach) / step);
        List<Integer> ground = new ArrayList<>(samples + 1);
        for (int i = 0; i <= samples; i++) {
            ground.add(ground(terrain, x + ux * step * i, z + uz * step * i));
        }
        return new FlightView.Profile(x, z, ux, uz, step, ground);
    }

    private static int ground(TerrainView terrain, double x, double z) {
        return height(terrain.ground((int) Math.floor(x), (int) Math.floor(z)));
    }

    private static int height(int y) {
        return y == TerrainView.UNKNOWN ? FlightView.UNKNOWN : y == TerrainView.VOID ? FlightView.VOID : y;
    }

    static FlightView.Phase phase(FlightPilot.Phase phase) {
        return switch (phase) {
            case TAKE_OFF -> FlightView.Phase.TAKE_OFF;
            case CLIMB -> FlightView.Phase.CLIMB;
            case CRUISE -> FlightView.Phase.CRUISE;
            case HOLD -> FlightView.Phase.HOLD;
            case DESCEND -> FlightView.Phase.DESCEND;
            case LAND -> FlightView.Phase.LAND;
            case DONE -> FlightView.Phase.IDLE;
        };
    }

    static FlightView.Note note(FlightPilot.Note note) {
        return switch (note) {
            case NONE -> FlightView.Note.NONE;
            case CHUNKS_NOT_LOADED -> FlightView.Note.CHUNKS_NOT_LOADED;
            case WAITING_FOR_CHUNKS -> FlightView.Note.WAITING_FOR_CHUNKS;
            case PULLING_UP -> FlightView.Note.PULLING_UP;
            case CLIMBING -> FlightView.Note.CLIMBING;
            case OUT_OF_ROCKETS -> FlightView.Note.OUT_OF_ROCKETS;
            case FINDING_SPOT -> FlightView.Note.FINDING_SPOT;
            case NO_GOOD_SPOT -> FlightView.Note.NO_GOOD_SPOT;
            case ELYTRA_LOW -> FlightView.Note.ELYTRA_LOW;
            case NO_PROGRESS -> FlightView.Note.NO_PROGRESS;
            case LANDING_SHORT -> FlightView.Note.LANDING_SHORT;
            case STOPPED -> FlightView.Note.STOPPED;
        };
    }

    private static FlightView.Course.Shape shape(FlightPilot.Course.Shape shape) {
        return switch (shape) {
            case STRAIGHT -> FlightView.Course.Shape.STRAIGHT;
            case SPIRAL -> FlightView.Course.Shape.SPIRAL;
            case CIRCLE -> FlightView.Course.Shape.CIRCLE;
        };
    }
}
