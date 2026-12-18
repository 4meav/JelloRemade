package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.i18n.JelloText;

import java.util.Locale;

/**
 * The words and colours of the E1 Profile card (round 2 board {@code r2-f5-e1-card}, build notes "Phase and note"):
 * the header's state word, the status line and the numbers. No drawing, so it is tested without a game.
 */
final class FlightCardText {
    /** The card's colours: blue cruising, amber climbing, mint landing, coral landing now. */
    enum Tone {
        BLUE(0xFF3B99FD), AMBER(0xFFFFAA55), MINT(0xFF72C95C), CORAL(0xFFFF5555);

        final int argb;

        Tone(int argb) {
            this.argb = argb;
        }
    }

    /** The header's state word and its colour. */
    record State(String word, Tone tone) {
    }

    private FlightCardText() {
    }

    /** True for the notes that mean it is coming down short of the target now. */
    static boolean landingNow(FlightView v) {
        return v.note() == FlightView.Note.ELYTRA_LOW || v.note() == FlightView.Note.NO_PROGRESS
                || v.note() == FlightView.Note.LANDING_SHORT || v.note() == FlightView.Note.STOPPED;
    }

    static State state(FlightView v) {
        if (landingNow(v)) {
            return new State(JelloText.t("elytra.card.landingNow", "Landing now"), Tone.CORAL);
        }
        return switch (v.phase()) {
            case TAKE_OFF, CLIMB -> new State(JelloText.t("elytra.card.climbing", "Climbing"), Tone.AMBER);
            case HOLD -> new State(JelloText.t("elytra.card.holding", "Holding"), Tone.BLUE);
            case DESCEND, LAND -> new State(JelloText.t("elytra.card.landing", "Landing"), Tone.MINT);
            default -> new State(JelloText.t("elytra.card.cruising", "Cruising"), Tone.BLUE);
        };
    }

    /** The status line's colour: the state's, amber when out of spare rockets. */
    static Tone statusTone(FlightView v) {
        if (!landingNow(v) && v.note() == FlightView.Note.OUT_OF_ROCKETS) {
            return Tone.AMBER;
        }
        return state(v).tone();
    }

    /** One line on why Jello does what it does: the note when there is one, else the phase. */
    static String status(FlightView v) {
        String note = switch (v.note()) {
            case ELYTRA_LOW -> JelloText.t("elytra.card.status.low", "Landing now · elytra nearly worn out");
            case NO_PROGRESS -> JelloText.t("elytra.card.status.stuck", "Landing now · no progress");
            case LANDING_SHORT -> JelloText.t("elytra.card.status.short", "Landing short · {0} is out of reach", v.label());
            case STOPPED -> JelloText.t("elytra.card.status.stopped", "Landing now · you stopped the flight");
            case CHUNKS_NOT_LOADED -> JelloText.t("elytra.card.status.chunks", "Chunks ahead not loaded · slowing down");
            case WAITING_FOR_CHUNKS -> JelloText.t("elytra.card.status.waiting", "Waiting for chunks");
            case PULLING_UP -> JelloText.t("elytra.card.status.pullUp", "Pulling up");
            case CLIMBING -> JelloText.t("elytra.card.status.spiral", "Spiralling up beside the cliff");
            case OUT_OF_ROCKETS -> JelloText.t("elytra.card.status.rockets", "No spare rockets · gliding only");
            case FINDING_SPOT -> JelloText.t("elytra.card.status.finding", "Finding a landing spot");
            case NO_GOOD_SPOT -> JelloText.t("elytra.card.status.wider", "Looking wider for a flat spot");
            case NONE -> null;
        };
        if (note != null) {
            return note;
        }
        return switch (v.phase()) {
            case TAKE_OFF -> JelloText.t("elytra.card.status.takeOff", "Taking off");
            case CLIMB -> FlightView.known(v.cruiseY())
                    ? JelloText.t("elytra.card.status.climbTo", "Climbing to Y {0}", v.cruiseY())
                    : JelloText.t("elytra.card.climbing", "Climbing");
            case CRUISE -> !FlightView.known(v.cruiseY()) ? JelloText.t("elytra.card.cruising", "Cruising")
                    : FlightView.known(v.highestAhead())
                    ? JelloText.t("elytra.card.status.cruise", "Cruising at Y {0} · {1} over the highest ground", v.cruiseY(),
                    v.cruiseY() - v.highestAhead())
                    : JelloText.t("elytra.card.status.cruiseAt", "Cruising at Y {0}", v.cruiseY());
            case HOLD -> JelloText.t("elytra.card.holding", "Holding");
            case DESCEND, LAND -> v.landing() != null && v.landing().water()
                    ? JelloText.t("elytra.card.status.water", "Water landing")
                    : JelloText.t("elytra.card.status.landAt", "Landing at {0}", v.label());
            case IDLE -> "";
        };
    }

    /**
     * The big distance: to where it lands (the target until a spot is chosen); while landing now, to the target, since
     * that is the trip that is cut short.
     */
    static double shownDistance(FlightView v, double x, double z) {
        return landingNow(v) ? Math.hypot(v.targetX() - x, v.targetZ() - z) : v.distanceLeft();
    }

    /** The time left, or a dash while landing now (the target is out of reach). */
    static String eta(FlightView v) {
        return landingNow(v) ? "—" : clock(v.etaSeconds());
    }

    /** {@code 1,240}. */
    static String distance(double blocks) {
        return String.format(Locale.ROOT, "%,d", Math.round(Math.max(0.0, blocks)));
    }

    /** {@code 0:41}, {@code 12:05}, {@code 1:02:03}. */
    static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** {@code 23 · 4 spare}, or {@code 12 · no spare}. */
    static String rockets(int rockets, int kept) {
        return kept > 0 ? JelloText.t("elytra.card.rockets", "{0} · {1} spare", rockets, kept)
                : JelloText.t("elytra.card.rocketsNoSpare", "{0} · no spare", rockets);
    }

    /** Amber when the rockets above the spare don't cover the trip. */
    static boolean rocketsShort(FlightView v) {
        return v.rockets() - v.rocketsKept() < v.rocketsNeeded();
    }

    /** Coral when the elytra won't last the trip. */
    static boolean elytraShort(FlightView v) {
        return v.elytraSeconds() < v.elytraSecondsNeeded();
    }

    /** After the up arrow: {@code 52 · Y 186}, or {@code Y 186} when the ground under you isn't known. */
    static String height(double y, int ground) {
        int feet = (int) Math.floor(y);
        return FlightView.known(ground) ? JelloText.t("elytra.card.height", "{0} · Y {1}", Math.max(0, feet - ground), feet)
                : JelloText.t("elytra.card.y", "Y {0}", feet);
    }
}
