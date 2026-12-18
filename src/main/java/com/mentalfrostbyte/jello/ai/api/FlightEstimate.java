package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What an elytra trip to a place would take from where the player is, worked out before take-off
 * ({@link ElytraFlight#estimate}): the Fly there card and the rows of the Go to list. Immutable; the autopilot keeps
 * one per target for about a second, so it is fine to ask every frame for every row. {@link #UNAVAILABLE} when there
 * is no autopilot (Classic mode), no world, or the place is in another dimension.
 *
 * <p>The numbers are rough, like {@link FlightView}'s ETA: the flight itself decides rockets as it goes (when it sinks
 * below its cruise height or slows down), so there is a count and {@link #roughRocketPoints} (about where), not a list
 * of places it will fire. Heights are feet y;
 * {@link FlightView#UNKNOWN} means not loaded on this client, {@link FlightView#VOID} no ground at all (the End).
 *
 * @param available           false only in {@link #UNAVAILABLE}
 * @param refusal             why Fly there would refuse now ("Wear an elytra first", "Need rockets in your hotbar to
 *                            take off", "You're already there"), else null; the numbers are filled in either way
 * @param distance            horizontal blocks to the place
 * @param airSeconds          about how long the trip takes, take-off to touchdown
 * @param cruiseY             the height it would cruise at, from the ground loaded on this client
 * @param rockets             plain rockets on the player (offhand, hotbar and inventory)
 * @param rocketsKept         rockets it keeps back for emergencies (the Keep spare setting)
 * @param rocketsNeeded       about how many rockets the trip takes
 * @param elytraSeconds       seconds of gliding the worn elytra has left (a spare it will swap in counts)
 * @param elytraSecondsNeeded about how many seconds of gliding the trip takes
 * @param profile             the ground from the player to the place, at most 64 columns; {@link FlightView#UNKNOWN}
 *                            past the loaded chunks
 * @param roughRocketPoints   about where the trip's rockets go off, nearest first: rough, see
 *                            {@link FlightView.RoughRocketPoint}; as many as {@link #rocketsNeeded}
 */
public record FlightEstimate(boolean available, @Nullable String refusal, double distance, int airSeconds, int cruiseY,
                             int rockets, int rocketsKept, int rocketsNeeded, int elytraSeconds, int elytraSecondsNeeded,
                             FlightView.Profile profile, List<FlightView.RoughRocketPoint> roughRocketPoints) {
    /** No estimate: no autopilot, no world, or another dimension. */
    public static final FlightEstimate UNAVAILABLE = new FlightEstimate(false, null, 0.0, 0, FlightView.UNKNOWN, 0, 0, 0, 0, 0,
            FlightView.NONE.profile());

    /** At most this many columns in {@link #profile}. */
    public static final int PROFILE_COLUMNS = 64;

    public FlightEstimate {
        roughRocketPoints = List.copyOf(roughRocketPoints);
    }

    /** The estimate without {@link #roughRocketPoints} (empty), as before they were added. */
    public FlightEstimate(boolean available, @Nullable String refusal, double distance, int airSeconds, int cruiseY,
                          int rockets, int rocketsKept, int rocketsNeeded, int elytraSeconds, int elytraSecondsNeeded,
                          FlightView.Profile profile) {
        this(available, refusal, distance, airSeconds, cruiseY, rockets, rocketsKept, rocketsNeeded, elytraSeconds,
                elytraSecondsNeeded, profile, List.of());
    }

    /** True when Fly there would take off now: an estimate, and nothing to refuse. */
    public boolean canFly() {
        return this.available && this.refusal == null;
    }
}
