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
