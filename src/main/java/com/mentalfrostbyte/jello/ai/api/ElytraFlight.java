package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Elytra flight for Jello AI's Go to ("Fly there"): flies the player with their elytra to a place and lands them
 * there. Elytra Autopilot (lane b5-elytra, a Jello module) installs itself with {@link #install}; until then
 * {@link #get()} returns {@link #IDLE}, which is never ready and refuses every flight, so the Go to screen can be built
 * against this before the module is there.
 *
 * <p>Client thread only; nothing blocks or throws for "can't": refusals come back as a {@link StartResult} or a false.
 */
public interface ElytraFlight {
    /** No autopilot installed: never ready, every flight refused. */
    ElytraFlight IDLE = new Idle();

    static ElytraFlight get() {
        ElytraFlight installed = Idle.installed;
        return installed != null ? installed : IDLE;
    }

    /** The autopilot (lane b5-elytra). {@code null} goes back to {@link #IDLE}. */
    static void install(@Nullable ElytraFlight flight) {
        Idle.installed = flight;
    }

    /** True when "Fly there" can be offered: in a world, an elytra worn, the module there (Jello mode). */
    boolean ready();

    /** One line for the player when {@link #ready()} is false ("Wear an elytra first"); null when ready. */
    @Nullable String unavailableReason();

    /**
     * Flies to {@code pos} and lands nearby: the landing finds the ground, so {@code yKnown} and the y are only a hint.
     * {@link StartResult.Outcome#STARTED} (job id 0) when it took off or changed course mid-flight, else
     * {@link StartResult.Outcome#REFUSED} with the reason ("Need rockets in your hotbar to take off", or {@code dim} is
     * another dimension).
     *
     * @param label what the player calls the place, for messages ("Home", "120 -340")
     */
    StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label);

    /**
     * {@link #flyTo(BlockPos, boolean, ResourceKey, String)} for a flight someone else reports on (Jello AI's Fly job,
     * whose toast says how it ended). With {@code quietEnding}, the autopilot doesn't announce how this flight ended: no
     * notification or chat line for landing, the player taking over, the elytra not opening or no place to land.
     * {@link #lastEnding()} still has it. Its other lines (the start, notes on the way) are as for any flight. A new
     * course mid-flight takes the newest call's choice.
     */
    default StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label, boolean quietEnding) {
        return this.flyTo(pos, yKnown, dim, label);
    }

    /** True while a flight runs (taking off, cruising or landing). */
    boolean flying();

    /**
     * Ends the flight; nothing when not flying. On the ground, taking off or in water it gives the controls back at once.
     * Mid-air it first lands at the nearest safe spot, the same landing as at a trip's end ({@link FlightView.Note#STOPPED}),
     * and gives them back once down: {@link #flying()} stays true until then, and {@link #lastEnding()} has the
     * {@link Ending.Outcome#STOPPED STOPPED} ending from this call on. Sneaking still hands the player the controls at once.
     */
    void stop();

    /**
     * The flight for drawing (flight card, path ribbon), {@link FlightView#NONE} when nothing flies. Built once a tick,
     * so it is cheap to read every frame; never null.
     */
    default FlightView view() {
        return FlightView.NONE;
    }

    /**
     * What a trip to {@code pos} would take from here, before take-off ({@link FlightEstimate}): air time, rockets,
     * elytra and the ground on the way. Kept per place for about a second, so it is cheap to ask every frame for every
     * row of a list; never null. {@link FlightEstimate#UNAVAILABLE} without the autopilot or for another dimension.
     *
     * @param yKnown whether {@code pos}'s y is the place's real height (used for the landing when its chunk isn't loaded)
     */
    default FlightEstimate estimate(BlockPos pos, boolean yKnown, ResourceKey<Level> dim) {
        return FlightEstimate.UNAVAILABLE;
    }

    /**
     * The autopilot's six flight settings, for the Elytra section of Jello AI Settings: the same settings as the module's
     * panel, so a change shows in both. {@link ElytraSettings#NONE} without the autopilot; never null.
     */
    default ElytraSettings settings() {
        return ElytraSettings.NONE;
    }

    // ---- Take-off choice, preview and how a flight ended (Go to's Fly there, the Jello AI queue) ---------------------

    /** Go to's "Take off" choice for a flight. */
    enum TakeOff {
        /** Takes off where the player stands. */
        FROM_HERE,
        /**
         * Walks first to {@link #takeOffSpot}, a higher spot nearby with room to jump and a clear climb, and takes off
         * there: less climbing and fewer rockets, out from under trees. Takes off where the player stands when there is
         * no such spot. The walk is Jello AI's; {@link #flyTo} always takes off where the player is.
         */
        HIGH_SPOT_FIRST
    }

    /** False when the player stands under the Nether's roof with no room to take off for {@code pos} from there. */
    default boolean roomToTakeOff(BlockPos pos, ResourceKey<Level> dim) {
        return true;
    }

    /**
     * Where {@link TakeOff#HIGH_SPOT_FIRST} walks to before taking off for {@code pos}: the feet position on top of a
     * column within about 32 blocks. Null when where the player stands is as good, nothing nearby is better,
     * mid-air, or without the autopilot. Kept per place for about a second, so cheap to ask every frame.
     */
    default @Nullable BlockPos takeOffSpot(BlockPos pos, ResourceKey<Level> dim) {
        return null;
    }

    /**
     * {@link #estimate(BlockPos, boolean, ResourceKey)} for a take-off from where {@code takeOff} takes off: from
     * {@link #takeOffSpot} for {@link TakeOff#HIGH_SPOT_FIRST} when there is one. The walk there isn't in the numbers.
     */
    default FlightEstimate estimate(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, TakeOff takeOff) {
        return this.estimate(pos, yKnown, dim);
    }

    /**
     * Shows the flight to {@code pos} in the world without taking off (Go to's "Preview in world"): the sky ribbon from
     * where it takes off ({@link #takeOffSpot} for {@link TakeOff#HIGH_SPOT_FIRST}) over the ground to the landing, and
     * the landing ring and pin. Shown whatever the Show path setting says, like a walking preview. A new call replaces
     * the last; it ends with {@link #cancelPreview}, when a flight starts, or on a world or dimension change. The walk to
     * the take-off spot is Jello AI's preview. False when nothing can be shown (no autopilot, another dimension).
     */
    default boolean preview(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label, TakeOff takeOff) {
        return false;
    }

    /** True while a {@link #preview} shows. */
    default boolean previewing() {
        return false;
    }

    /** Ends the {@link #preview}; nothing when none shows. */
    default void cancelPreview() {
    }

    /**
     * How a flight ended, for a job that runs one (the Jello AI queue).
     *
     * @param flight       which flight: one more for each flight {@link #flyTo} starts (a new course mid-flight is the
     *                     same flight), so a job can tell its own flight's ending from the one before
     * @param message      the line the autopilot showed ("Landed 7 blocks from Home", "Autopilot off: you're flying")
     * @param distanceLeft blocks from the place (across, not up) when it ended, for "Stopped 40 m short"
     */
    record Ending(long flight, Outcome outcome, String message, double distanceLeft) {
        public enum Outcome {
            /** On the ground (or kept afloat in water) at or near the place. */
            LANDED,
            /** The player took over (sneak, the module switched off) or {@link #stop()} was called. */
            STOPPED,
            /** It didn't get there: the elytra wouldn't open, no safe place to land, death, a world change. */
            FAILED
        }
    }

    /**
     * How the last flight ended: null while one flies (except one landing after {@link #stop()}) and before the first. Cleared when {@link #flyTo} starts a
     * flight, so a job that started one reads its own ending once {@link #flying()} goes false; compare
     * {@link Ending#flight()} with {@link #flightNumber()} read just after {@link #flyTo} to be sure.
     */
    default @Nullable Ending lastEnding() {
        return null;
    }

    /** The number of the flight running now or last ({@link Ending#flight()}); 0 before the first. */
    default long flightNumber() {
        return 0L;
    }

    /** {@link #IDLE}, and where {@link #install} keeps the autopilot. */
    final class Idle implements ElytraFlight {
        static volatile @Nullable ElytraFlight installed;

        private Idle() {
        }

        private static String reason() {
            return JelloText.t("ai.elytra.notInstalled", "Elytra Autopilot is a Jello module");
        }

        @Override
        public boolean ready() {
            return false;
        }

        @Override
        public String unavailableReason() {
            return reason();
        }

        @Override
        public StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
            return StartResult.refused(reason());
        }

        @Override
        public boolean flying() {
            return false;
        }

        @Override
        public void stop() {
        }
    }
}
