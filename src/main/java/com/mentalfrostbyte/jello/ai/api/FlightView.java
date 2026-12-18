package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One elytra flight for drawing ({@link ElytraFlight#view()}): the flight card, the path ribbon, the Atlas line. A
 * snapshot the autopilot builds once a tick, immutable, so it is fine to read every frame; compare by reference to see
 * a change. {@link #NONE} when nothing flies.
 *
 * <p>Heights are block y of the feet (a column's ground is where you would stand on it). {@link #UNKNOWN} means the
 * chunk isn't loaded on this client; {@link #VOID} means a column with no ground at all (the End).
 *
 * @param phase               what the flight is doing; {@link Phase#IDLE} only in {@link #NONE}
 * @param note                why it is doing something unusual, else {@link Note#NONE}
 * @param targetX             where the player asked to go (block centre)
 * @param targetZ             where the player asked to go (block centre)
 * @param label               what the player calls the place ("Home", "1300 400")
 * @param landing             where it will come down, once a spot near the target is chosen, else null
 * @param course              which way it is going now
 * @param cruiseY             the height it is heading for now, or {@link #UNKNOWN} before the cruise is planned
 * @param highestAhead        the highest ground in the look-ahead, or {@link #UNKNOWN}
 * @param loadedAhead         blocks ahead along the course whose chunks are loaded
 * @param profile             the ground along the course ahead
 * @param distanceLeft        horizontal blocks from the player to where it will land (the target before a spot is chosen)
 * @param etaSeconds          about how long until it is on the ground
 * @param rockets             plain rockets on the player (offhand, hotbar and inventory)
 * @param rocketsKept         rockets it keeps back for emergencies (the Keep spare setting)
 * @param rocketsNeeded       about how many rockets the rest of the trip takes
 * @param elytraSeconds       seconds of gliding the worn elytra has left (a spare it will swap in counts)
 * @param elytraSecondsNeeded about how many seconds of gliding the rest of the trip takes
 * @param roughRocketPoints   about where the rest of the trip's rockets go off, nearest first: rough, see
 *                            {@link RoughRocketPoint}; laid out again when the flight replans (a new spot, a new cruise
 *                            height, climb to cruise to descent), and the ones passed drop off. Empty when it needs none
 */
public record FlightView(Phase phase, Note note, double targetX, double targetZ, String label, @Nullable Landing landing,
                         Course course, int cruiseY, int highestAhead, int loadedAhead, Profile profile, double distanceLeft,
                         int etaSeconds, int rockets, int rocketsKept, int rocketsNeeded, int elytraSeconds,
                         int elytraSecondsNeeded, List<RoughRocketPoint> roughRocketPoints) {
    /** A height or column that isn't known: its chunk isn't loaded on this client. */
    public static final int UNKNOWN = Integer.MIN_VALUE;
    /** A column with no ground at all (the End's void). */
    public static final int VOID = Integer.MIN_VALUE + 1;

    /** Nothing flies. */
    public static final FlightView NONE = new FlightView(Phase.IDLE, Note.NONE, 0.0, 0.0, "", null,
            new Course(Course.Shape.STRAIGHT, 0.0, 0.0, 0.0, 0.0, 0.0), UNKNOWN, UNKNOWN, 0,
            new Profile(0.0, 0.0, 0.0, 0.0, 1, List.of()), 0.0, 0, 0, 0, 0, 0, 0);

    public FlightView {
        roughRocketPoints = List.copyOf(roughRocketPoints);
    }

    /** The view without {@link #roughRocketPoints} (empty), as before they were added. */
    public FlightView(Phase phase, Note note, double targetX, double targetZ, String label, @Nullable Landing landing,
                      Course course, int cruiseY, int highestAhead, int loadedAhead, Profile profile, double distanceLeft,
                      int etaSeconds, int rockets, int rocketsKept, int rocketsNeeded, int elytraSeconds,
                      int elytraSecondsNeeded) {
        this(phase, note, targetX, targetZ, label, landing, course, cruiseY, highestAhead, loadedAhead, profile,
                distanceLeft, etaSeconds, rockets, rocketsKept, rocketsNeeded, elytraSeconds, elytraSecondsNeeded, List.of());
    }

    public boolean flying() {
        return this.phase != Phase.IDLE;
    }

    /** True for a height that is a real ground or flight level (not {@link #UNKNOWN} or {@link #VOID}). */
    public static boolean known(int y) {
        return y > VOID;
    }

    public enum Phase {
        /** Not flying ({@link #NONE}). */
        IDLE,
        /** Getting off the ground: jump, open the wings, the first rocket. */
        TAKE_OFF,
        /** Climbing to the cruise height. */
        CLIMB,
        CRUISE,
        /** Circling where it is while the chunks ahead load. */
        HOLD,
        /** Gliding down towards the landing. */
        DESCEND,
        /** Over the spot: circling down and the last leg in. */
        LAND
    }

    public enum Note {
        NONE,
        /** The chunks ahead aren't loaded: slowing down. */
        CHUNKS_NOT_LOADED,
        /** Circling until the chunks ahead load. */
        WAITING_FOR_CHUNKS,
        /** Pulling up over ground that came close. */
        PULLING_UP,
        /** Spiralling up beside ground too steep to climb straight. */
        CLIMBING,
        /** No rockets above the kept ones: gliding only. */
        OUT_OF_ROCKETS,
        /** Circling the target while the ground around it loads, to pick a spot. */
        FINDING_SPOT,
        /** No flat spot near the target: looking wider. */
        NO_GOOD_SPOT,
        /** Landing now: the elytra is nearly worn out. */
        ELYTRA_LOW,
        /** Landing now: no progress for a long time. */
        NO_PROGRESS,
        /** Landing short: the target is out of reach. */
        LANDING_SHORT,
        /** Landing now: the flight was stopped mid-air ({@link ElytraFlight#stop()}); the autopilot lets go once down. */
        STOPPED
    }

    /**
     * Where it will come down.
     *
     * @param y           feet height on the spot
     * @param water       true for a water landing (no land near the target)
     * @param provisional true while the ground around the target is still loading: a better spot may replace it
     */
    public record Landing(int x, int y, int z, boolean water, boolean provisional) {
    }

    /**
     * Which way it is going: {@link Shape#STRAIGHT} towards {@code (toX, toZ)}, or round a circle at {@code (centreX,
     * centreZ)} with {@code radius} ({@link Shape#SPIRAL} climbing beside a cliff, {@link Shape#CIRCLE} holding or
     * circling the spot). {@code (toX, toZ)} is always where it goes next after the circle: the landing spot, else the
     * target.
     */
    public record Course(Shape shape, double toX, double toZ, double centreX, double centreZ, double radius) {
        public enum Shape {
            STRAIGHT,
            SPIRAL,
            CIRCLE
        }
    }

    /**
     * About here a rocket goes off: rough, never an exact place it will fire. The pilot fires as it goes (when it sinks
     * below its cruise height or slows down), so the real places wander from these; draw them as approximate marks.
     * Worked out from the same numbers as the rocket count, one point per rocket: the climb's rockets at the start,
     * about one a climb of 30 blocks, then the rest along the cruise, about one every 300 blocks (closer together when
     * the count needs it), none on the glide down to the spot. Points lie on the straight line from the player towards
     * the destination ({@link Course#toX()}/{@link Course#toZ()}, or the place for a {@link FlightEstimate}).
     *
     * @param x     block x, about
     * @param z     block z, about
     * @param along horizontal blocks from the player along that line, so it can go on a side view next to
     *              {@link Profile} ({@code along / step} is the column)
     */
    public record RoughRocketPoint(double x, double z, double along) {
    }

    /**
     * The ground from the player towards {@link Course#toX()}/{@link Course#toZ()}: {@code ground.get(i)} is the ground
     * at {@code (fromX + dirX * step * i, fromZ + dirZ * step * i)}, as far as the trip goes or the look-ahead reaches.
     * Each entry is a feet height, {@link #UNKNOWN} or {@link #VOID}.
     *
     * @param dirX unit direction (with {@code dirZ}); 0, 0 when already over the destination
     */
    public record Profile(double fromX, double fromZ, double dirX, double dirZ, int step, List<Integer> ground) {
        public Profile {
            ground = List.copyOf(ground);
        }
    }
}
