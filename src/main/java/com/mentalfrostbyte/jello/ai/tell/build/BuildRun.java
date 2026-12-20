package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * One build, as the steps the chat column lists (board mb01): each step goes pending → active → done, or ends the
 * build as failed, short of a hook (amber) or blocked by the server (lock). Steps run in order and a build ends once.
 * The writer appends events from its thread; the screen replays them through {@link StepPacer}, so a step is shown
 * when it really happened and never faster than the pacer allows.
 */
public final class BuildRun {

    /** The seven rows of the chat column, in order. */
    public enum Step {
        UNDERSTAND, HOOKS, RULES, WRITE, CHECK, TEST, READY
    }

    public enum Status {
        PENDING, ACTIVE, DONE,
        /** Failed: the model, or the check after its retries (red ×). */
        FAILED,
        /** A part Jello can't do yet (amber !). */
        SHORT,
        /** This server's rules block it (red lock). */
        LOCKED
    }

    /** How the build ended. */
    public enum Outcome {
        /** Saved, off: the card with Switch on. */
        READY,
        /** A part needs a hook Jello doesn't have. */
        CANT_BUILD,
        /** This server's rules block it. */
        NOT_ALLOWED,
        /** No model set up, the cap, or the model failed: {@link Event.Ended#failure}. */
        MODEL_FAILED,
        /** The check or the tests still fail after the retries. */
        CHECK_FAILED,
        /** Installing it failed. */
        NOT_SAVED
    }

    /** What a request asks the model for. */
    public enum Ask {
        PLAN, SCRIPT,
        /** The script again, with the check's problems or the tests that failed. */
        FIX
    }

    /** Something that happened, in order. */
    public sealed interface Event {
        /** A step's new status and its detail line. */
        record StepChanged(Step step, Status status, String detail) implements Event {
        }

        /** What the model understood. */
        record Planned(ModulePlan plan) implements Event {
        }

        /** The script so far, for try {@code attempt} (1 to 3); later events replace it. */
        record Scripted(String script, int attempt) implements Event {
        }

        /** The check's answer for try {@code attempt}. */
        record Checked(ModuleEngine.Check check, int attempt) implements Event {
        }

        record Tested(ModuleEngine.TestRun run) implements Event {
        }

        /**
         * A request that went out, its text turn by turn as it was sent: the player's words, the plan and what to fix
         * from Jello's side, the model's own earlier scripts from the model's.
         */
        record Sent(Ask ask, List<ModelCall.Turn> turns, String service, String model) implements Event {
        }

        /** One request's cost; {@code known} false when the service has no prices. */
        record Spent(double dollars, boolean known) implements Event {
        }

        /** The build ended. {@code failure} is set for {@link Outcome#MODEL_FAILED}. */
        record Ended(Outcome outcome, @Nullable TellFailure failure, ModuleEngine.@Nullable Installed installed) implements Event {
        }
    }

    /** An event and when it happened (ms). */
    public record Timed(Event event, long at) {
    }

    private final LongSupplier clock;
    private final List<Timed> events = new ArrayList<>();
    private final Map<Step, Status> status = new EnumMap<>(Step.class);
    private @Nullable Outcome outcome;
    private volatile boolean cancelled;

    public BuildRun(LongSupplier clock) {
        this.clock = clock;
        for (Step step : Step.values()) {
            this.status.put(step, Status.PENDING);
        }
    }

    // ---- Writer side -------------------------------------------------------------------------------------------

    /** Starts {@code step}: it must be pending, every earlier step done, and the build not ended. */
    public synchronized void start(Step step, String detail) {
        this.open();
        if (this.status.get(step) != Status.PENDING) {
            throw new IllegalStateException(step + " is " + this.status.get(step));
        }
        for (Step earlier : Step.values()) {
            if (earlier == step) {
                break;
            }
            if (this.status.get(earlier) != Status.DONE) {
                throw new IllegalStateException(step + " before " + earlier + " is done");
            }
        }
        this.set(step, Status.ACTIVE, detail);
    }

    /** A new detail for the active {@code step} ("Fixing 2 problems · try 2 of 3"). */
    public synchronized void detail(Step step, String detail) {
        this.active(step);
        this.add(new Event.StepChanged(step, Status.ACTIVE, detail));
    }

    public synchronized void done(Step step, String detail) {
        if (step == Step.READY) {
            throw new IllegalStateException("READY ends with ready()");
        }
        this.active(step);
        this.set(step, Status.DONE, detail);
    }

    /** READY done and the build ended: saved, off. */
    public synchronized void ready(String detail, ModuleEngine.Installed installed) {
        this.active(Step.READY);
        this.set(Step.READY, Status.DONE, detail);
        this.end(Outcome.READY, null, installed);
    }

    /**
     * Ends the build at the active {@code step} with {@code status} (FAILED, SHORT or LOCKED) and {@code outcome}.
     */
    public synchronized void fail(Step step, Status status, String detail, Outcome outcome, @Nullable TellFailure failure) {
        if (status == Status.PENDING || status == Status.ACTIVE || status == Status.DONE) {
            throw new IllegalArgumentException(String.valueOf(status));
        }
        this.active(step);
        this.set(step, status, detail);
        this.end(outcome, failure, null);
    }

    /** Ends the build before or between steps (no model set up, the cap): nothing was sent for what's left. */
    public synchronized void stop(TellFailure failure) {
        this.open();
        Step active = this.activeStep();
        if (active != null) {
            this.set(active, Status.FAILED, failure.title());
        }
        this.end(Outcome.MODEL_FAILED, failure, null);
    }

    public synchronized void plan(ModulePlan plan) {
        this.open();
        this.add(new Event.Planned(plan));
    }

    public synchronized void script(String script, int attempt) {
        this.open();
        this.add(new Event.Scripted(script, attempt));
    }

    public synchronized void checked(ModuleEngine.Check check, int attempt) {
        this.open();
        this.add(new Event.Checked(check, attempt));
    }

    public synchronized void tested(ModuleEngine.TestRun run) {
        this.open();
        this.add(new Event.Tested(run));
    }

    /** Keeps a request that went out to {@code service}'s {@code model}, for "What was sent". */
    public synchronized void sent(Ask ask, List<ModelCall.Turn> turns, String service, String model) {
        this.add(new Event.Sent(ask, List.copyOf(turns), service, model));
    }

    /** Counts a request's cost; allowed after the end too (the answer that ended it). */
    public synchronized void spent(double dollars, boolean known) {
        this.add(new Event.Spent(dollars, known));
    }

    /** The player closed the screen or sent a change: the writer stops at its next step. */
    public void cancel() {
        this.cancelled = true;
    }

    public boolean cancelled() {
        return this.cancelled;
    }

    // ---- Reader side -------------------------------------------------------------------------------------------

    public synchronized List<Timed> events() {
        return List.copyOf(this.events);
    }

    public synchronized @Nullable Outcome outcome() {
        return this.outcome;
    }

    public synchronized Status status(Step step) {
        return this.status.get(step);
    }

    public synchronized @Nullable Step activeStep() {
        for (Step step : Step.values()) {
            if (this.status.get(step) == Status.ACTIVE) {
                return step;
            }
        }
        return null;
    }

    // ---- Inside ------------------------------------------------------------------------------------------------

    private void open() {
        if (this.outcome != null) {
            throw new IllegalStateException("The build already ended: " + this.outcome);
        }
    }

    private void active(Step step) {
        this.open();
        if (this.status.get(step) != Status.ACTIVE) {
            throw new IllegalStateException(step + " is " + this.status.get(step));
        }
    }

    private void set(Step step, Status status, String detail) {
        this.status.put(step, status);
        this.add(new Event.StepChanged(step, status, detail));
    }

    private void end(Outcome outcome, @Nullable TellFailure failure, ModuleEngine.@Nullable Installed installed) {
        this.outcome = outcome;
        this.add(new Event.Ended(outcome, failure, installed));
    }

    private void add(Event event) {
        this.events.add(new Timed(event, this.clock.getAsLong()));
    }
}
