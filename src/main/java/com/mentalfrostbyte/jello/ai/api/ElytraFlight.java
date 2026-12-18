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

    /** True while a flight runs (taking off, cruising or landing). */
    boolean flying();

    /** Ends the flight and gives the controls back; nothing when not flying. */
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
