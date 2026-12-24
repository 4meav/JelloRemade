package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every word the box and the cards show, apart from drawing (boards t01 to t03, t05e): the box's state line, the
 * line under the box for a failure, the cards' header, chips and cost line, and the session line in Settings. The
 * screens only lay these out.
 */
public final class TellLines {
    private TellLines() {
    }

    /** The icon a line starts with (the boards' {@code lock}, {@code x}, {@code clock}, ... icons). */
    public enum Icon {
        SPARK, LOCK, X, CLOCK, WARN, BOX, CHAT
    }

    /** How the title is coloured. */
    public enum Tone {
        NEUTRAL, OK, WARN, DANGER
    }

    /** The one button on a line. */
    public enum Action {
        NONE,
        /** Opens the first-use sheet ("Turn on…"). */
        TURN_ON,
        /** Opens the first-use sheet at the key ("Set up…"). */
        SET_UP,
        /** Opens Settings › Tell Jello ("Settings…"). */
        SETTINGS,
        /** Opens the cap menu ("Raise cap…"). */
        RAISE_CAP,
        /** Sends the same words again ("Try again"). */
        TRY_AGAIN;

        /** The button's words, or "" for none. */
        public String label() {
            return switch (this) {
                case NONE -> "";
                case TURN_ON -> JelloText.t("ai.tell.action.turnOn", "Turn on…");
                case SET_UP -> JelloText.t("ai.tell.action.setUp", "Set up…");
                case SETTINGS -> JelloText.t("ai.tell.action.settings", "Settings…");
                case RAISE_CAP -> JelloText.t("ai.tell.action.raiseCap", "Raise cap…");
                case TRY_AGAIN -> JelloText.t("ai.tell.action.tryAgain", "Try again");
            };
        }
    }

    /** One line: icon, title, the smaller words under it, and its button. */
    public record Line(Icon icon, Tone tone, String title, String detail, Action action) {
    }

    /** A chip on a card ("Ready", "Asks first", "Not allowed here"). */
    public record Chip(String text, Tone tone) {
    }

    /** The line under the box for {@code failure}. */
    public static Line failure(TellFailure failure) {
        String title = failure.title();
        String detail = failure.detail();
        return switch (failure.kind()) {
            case OFF -> new Line(Icon.SPARK, Tone.NEUTRAL, title, detail, Action.TURN_ON);
            case NO_KEY -> new Line(Icon.LOCK, Tone.NEUTRAL, title, detail, Action.SET_UP);
            case NOT_SET_UP -> new Line(Icon.BOX, Tone.NEUTRAL, title, detail, Action.SETTINGS);
            case CAP_REACHED -> new Line(Icon.CLOCK, Tone.WARN, title, detail, Action.RAISE_CAP);
            case NOT_AVAILABLE -> new Line(Icon.BOX, Tone.NEUTRAL, title, detail, Action.NONE);
            case BUSY_SENDING -> new Line(Icon.CLOCK, Tone.NEUTRAL, title, detail, Action.NONE);
            case EMPTY -> new Line(Icon.CHAT, Tone.NEUTRAL, title, detail, Action.NONE);
            case BAD_KEY -> new Line(Icon.LOCK, Tone.DANGER, title, detail, Action.SETTINGS);
            case BILLING -> new Line(Icon.WARN, Tone.WARN, title, detail, Action.NONE);
            case NOT_ALLOWED -> new Line(Icon.LOCK, Tone.WARN, title, detail, Action.SETTINGS);
            case RATE_LIMIT -> new Line(Icon.CLOCK, Tone.WARN, title, detail, Action.NONE);
            case BUSY -> new Line(Icon.CLOCK, Tone.NEUTRAL, title, detail, Action.TRY_AGAIN);
            case OFFLINE, TIMEOUT, UNREADABLE -> new Line(Icon.X, Tone.NEUTRAL, title, detail, Action.TRY_AGAIN);
            case BAD_REQUEST, REFUSAL, CUT_OFF -> new Line(Icon.CHAT, Tone.NEUTRAL, title, detail, Action.TRY_AGAIN);
        };
    }

    /** What the box says instead of its placeholder, or null when it is ready or sending. */
    public static @Nullable Line state(TellJello tell) {
        return switch (tell.state()) {
            case OFF -> failure(TellFailure.off());
            case NO_KEY -> failure(TellFailure.noKey());
            // Ollama picks the first installed model at Refresh, so none picked means none was found there.
            case NOT_SET_UP -> failure(tell.provider() == TellProvider.OLLAMA && tell.ollamaModels().isEmpty()
                    ? TellFailure.noOllamaModels() : TellFailure.noModel());
            case CAP_REACHED -> {
                // In the box nothing was sent yet, so no "Nothing was sent…": the title and Raise cap… say it (board t05e).
                Line cap = failure(TellFailure.capReached(TellJello.capText(tell.settings().spendCap())));
                yield new Line(cap.icon(), cap.tone(), cap.title(), "", cap.action());
            }
            case NOT_AVAILABLE -> failure(TellFailure.notAvailable(tell.unavailableReason() != null ? tell.unavailableReason()
                    : JelloText.t("ai.engine.notRunning", "Jello AI is not running")));
            case READY, SENDING -> null;
        };
    }

    /** The box's empty words. */
    public static String placeholder() {
        return JelloText.t("ai.tell.box.placeholder", "Tell Jello what to do… “mine 20 iron then go home”");
    }

    /** "Asking Haiku 5.5…", while a request is out. */
    public static String asking(TellJello tell) {
        String model = tell.modelName();
        return model.isEmpty() ? JelloText.t("ai.tell.box.askingPlain", "Asking…") : JelloText.t("ai.tell.box.asking", "Asking {0}…", model);
    }

    /** The line under the box when the model made no job. */
    public static Line notUnderstood(TellPlan plan) {
        String reason = plan.notUnderstood();
        String example = JelloText.t("ai.tell.notUnderstood.try", "Try “mine 20 iron then go home”.");
        String detail = reason == null || reason.isBlank() ? example
                : plan.provider() == TellProvider.BUILT_IN ? reason // its own words, with an example where one helps
                : "“" + reason + "” " + example;
        return new Line(Icon.CHAT, Tone.NEUTRAL, JelloText.t("ai.tell.notUnderstood", "Jello didn't understand that"), detail,
                Action.TRY_AGAIN);
    }

    /** "Jello understood · 3 jobs · 1 can run here", "… · 2 left out (8 at most)". */
    public static String header(TellPlan plan) {
        int jobs = plan.cards().size();
        long ready = plan.cards().stream().filter(TellCard::ready).count();
        List<String> parts = new ArrayList<>();
        parts.add(JelloText.t("ai.tell.header", "Jello understood"));
        parts.add(jobs == 1 ? JelloText.t("ai.tell.header.oneJob", "1 job") : JelloText.t("ai.tell.header.jobs", "{0} jobs", jobs));
        if (ready < jobs) {
            parts.add(JelloText.t("ai.tell.header.canRun", "{0} can run here", ready));
        }
        if (plan.leftOut() > 0) {
            parts.add(JelloText.t("ai.tell.header.leftOut", "{0} left out ({1} at most)", plan.leftOut(), TellParser.MAX_JOBS));
        }
        if (plan.mode() == TellParser.StartMode.AFTER_CURRENT_JOB) {
            parts.add(JelloText.t("ai.tell.header.after", "after the running job"));
        }
        return String.join(" · ", parts);
    }

    /** "Haiku 5.5 · 2,431 in · 212 out · about 0.02 ¢", "… · cost unknown", "… · free". */
    public static String costLine(TellPlan plan) {
        if (plan.provider() == TellProvider.BUILT_IN) {
            return String.join(" · ", plan.modelName(), JelloText.t("ai.tell.cost.free", "free"), JelloText.t("ai.tell.cost.nothingSent", "nothing was sent"));
        }
        ModelReply.Usage usage = plan.usage();
        String cost;
        if (plan.provider() == TellProvider.OLLAMA) {
            cost = JelloText.t("ai.tell.cost.free", "free");
        } else if (!plan.cost().known()) {
            cost = JelloText.t("ai.tell.cost.unknown", "cost unknown");
        } else {
            cost = JelloText.t("ai.tell.cost.about", "about {0}", money(plan.cost().dollars()));
        }
        return String.join(" · ", plan.modelName(),
                JelloText.t("ai.tell.cost.in", "{0} in", count(usage.allInput())),
                JelloText.t("ai.tell.cost.out", "{0} out", count(usage.outputTokens())), cost);
    }

    /** Settings' "Last: 2,431 tokens in, 212 out (2,219 read from cache) · Haiku 5.5". */
    public static String lastRequest(TellPlan plan) {
        ModelReply.Usage usage = plan.usage();
        String text = JelloText.t("ai.tell.session.last", "Last: {0} tokens in, {1} out", count(usage.allInput()),
                count(usage.outputTokens()));
        if (usage.cacheReadTokens() > 0) {
            text += " " + JelloText.t("ai.tell.session.cached", "({0} read from cache)", count(usage.cacheReadTokens()));
        }
        return text + " · " + plan.modelName();
    }

    /** The chip on a card. */
    public static Chip chip(TellCard card) {
        if (!card.ready()) {
            return card.permission() == Permission.Value.OFF
                    ? new Chip(JelloText.t("ai.tell.chip.notAllowed", "Not allowed here"), Tone.DANGER)
                    : new Chip(JelloText.t("ai.tell.chip.cantRun", "Can't run"), Tone.DANGER);
        }
        Permission.Value permission = card.permission();
        if (permission == null) {
            return new Chip(JelloText.t("ai.tell.chip.ready", "Ready"), Tone.OK);
        }
        return switch (permission) {
            case ASK -> new Chip(JelloText.t("ai.tell.chip.asks", "Asks first"), Tone.WARN);
            case GUIDE_ONLY -> new Chip(JelloText.t("ai.tell.chip.guide", "Guide only"), Tone.WARN);
            case WARN -> new Chip(JelloText.t("ai.tell.chip.warn", "Against the rules"), Tone.WARN);
            case AGAINST_RULES -> new Chip(JelloText.t("ai.tell.chip.against", "Runs against the rules"), Tone.WARN);
            case ALLOWED, OFF -> new Chip(JelloText.t("ai.tell.chip.ready", "Ready"), Tone.OK);
        };
    }

    /** Settings' "This session": "14 requests · about 0.4 ¢ of $1.00", "… · 2 at unknown prices". */
    public static String session(TellJello tell) {
        List<String> parts = new ArrayList<>();
        int requests = tell.sessionRequests();
        parts.add(requests == 1 ? JelloText.t("ai.tell.session.one", "1 request")
                : JelloText.t("ai.tell.session.requests", "{0} requests", requests));
        if (tell.provider().paid()) {
            Double cap = tell.settings().spendCap();
            String spent = money(tell.sessionCost());
            parts.add(cap == null ? JelloText.t("ai.tell.cost.about", "about {0}", spent)
                    : JelloText.t("ai.tell.session.ofCap", "about {0} of {1}", spent, TellJello.capText(cap)));
        }
        if (tell.sessionUnpriced() > 0) {
            parts.add(JelloText.t("ai.tell.session.unpriced", "{0} at unknown prices", tell.sessionUnpriced()));
        }
        return String.join(" · ", parts);
    }

    /** "0.02 ¢", "1.4 ¢", "$0.12", "$2.40". */
    public static String money(double dollars) {
        if (dollars < 0.10) {
            double cents = dollars * 100.0;
            String text = cents < 0.1 ? String.format(Locale.ROOT, "%.2f", cents) : String.format(Locale.ROOT, "%.1f", cents);
            return text + " ¢";
        }
        return String.format(Locale.ROOT, "$%.2f", dollars);
    }

    /** "2,431". */
    public static String count(long n) {
        return String.format(Locale.ROOT, "%,d", n);
    }
}
