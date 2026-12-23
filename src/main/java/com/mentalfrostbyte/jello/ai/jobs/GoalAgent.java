package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.ModelReply;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The model that plans and drives a goal (CR-B5-AI-AGENT, boards G3 to G5): Tell Jello's provider, key, model and
 * spending cap, asked on its own thread. One question at a time; the goal asks again after each action with what
 * happened. Pure where it can be: {@link #parse} turns an answer into a {@link Decision}.
 */
public final class GoalAgent {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello AI");
    /** It stops asking after this many questions in one goal. */
    static final int MAX_CALLS = 200;
    static final int MAX_TOKENS = 2000;
    /** Lines of what happened it is told, newest last. */
    static final int HISTORY = 40;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Jello goal agent");
        t.setDaemon(true);
        return t;
    });

    /** Who answers: Tell Jello, or a test's canned model. */
    interface Brain {
        TellJello.Called call(ModelCall call) throws TellFailure, InterruptedException;

        @Nullable TellFailure blocked();
    }

    static Brain brain = new Brain() {
        @Override
        public TellJello.Called call(ModelCall call) throws TellFailure, InterruptedException {
            return TellJello.get().call(call);
        }

        @Override
        public @Nullable TellFailure blocked() {
            return TellJello.get().callBlocked();
        }
    };

    /** True when a goal can be planned by the model now. */
    public static boolean ready() {
        try {
            return brain.blocked() == null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** One step the model wrote. */
    record PlanStep(String label, @Nullable String detail, @Nullable String icon) {
    }

    /**
     * One answer: the new plan (null: unchanged), the step it is on, the action and its input, why, or the error that
     * kept it from answering.
     */
    record Decision(@Nullable List<PlanStep> plan, int current, @Nullable String action, JsonObject input,
                    @Nullable String why, @Nullable String error) {
        static Decision failed(String error) {
            return new Decision(null, -1, null, new JsonObject(), null, error);
        }
    }

    private @Nullable Future<Decision> pending;
    private int calls;
    private double dollars;
    private boolean costKnown = true;
    private String model = "";
    private final List<String> history = new ArrayList<>();

    int calls() {
        return this.calls;
    }

    double dollars() {
        return this.dollars;
    }

    boolean costKnown() {
        return this.costKnown;
    }

    String model() {
        return this.model;
    }

    boolean waiting() {
        return this.pending != null;
    }

    List<String> history() {
        return this.history;
    }

    /** Adds a line to what the model is told next time ("go_to 12 64 -30: arrived"). */
    void heard(String line) {
        LOGGER.info("[goal agent] heard: {}", line);
        this.history.add(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + " " + line);
        while (this.history.size() > HISTORY) {
            this.history.remove(0);
        }
    }

    /** Asks what to do next; {@code sight} is the whole state as text. */
    void ask(String sight) {
        this.calls++;
        this.pending = WORKER.submit(() -> this.decide(sight));
    }

    /** The answer, once it is there; null while it is still thinking. */
    @Nullable Decision poll() {
        Future<Decision> f = this.pending;
        if (f == null || !f.isDone()) {
            return null;
        }
        this.pending = null;
        try {
            return f.get();
        } catch (Exception e) {
            return Decision.failed(JelloText.t("ai.agent.noAnswer", "The model didn't answer"));
        }
    }

    void cancel() {
        Future<Decision> f = this.pending;
        if (f != null) {
            f.cancel(true);
            this.pending = null;
        }
    }

    private Decision decide(String sight) {
        ModelCall call = new ModelCall(GoalAgentPrompt.SYSTEM, GoalAgentPrompt.TOOLS, List.of(ModelCall.Turn.user(sight)),
                MAX_TOKENS, null);
        try {
            TellJello.Called called = brain.call(call);
            synchronized (this) {
                this.dollars += called.cost().dollars();
                this.costKnown &= called.cost().known();
                this.model = called.model();
            }
            Decision d = parse(called.reply());
            LOGGER.info("[goal agent] call {} ({}, ${}): {}{} why: {}", this.calls, called.model(),
                    String.format(java.util.Locale.ROOT, "%.4f", this.dollars), d.action(),
                    d.input() != null ? GoalActs.args(d.input()) : "", d.error() != null ? d.error() : d.why());
            return d;
        } catch (TellFailure f) {
            LOGGER.info("[goal agent] call {} failed: {}", this.calls, f.title());
            return Decision.failed(f.title());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Decision.failed(JelloText.t("ai.agent.noAnswer", "The model didn't answer"));
        }
    }

    /** The plan and the one action in {@code reply}. */
    static Decision parse(ModelReply reply) {
        List<PlanStep> plan = null;
        int current = -1;
        String action = null;
        JsonObject input = new JsonObject();
        for (ModelReply.ToolCall call : reply.calls()) {
            JsonObject in = call.input() != null ? call.input() : new JsonObject();
            if (call.name().equals(GoalAgentPrompt.PLAN)) {
                plan = steps(in);
                current = in.has("current") && in.get("current").isJsonPrimitive() ? in.get("current").getAsInt() : 0;
            } else if (action == null) {
                action = call.name();
                input = in;
            }
        }
        if (action == null) {
            return new Decision(plan, current, null, input, null,
                    JelloText.t("ai.agent.noAction", "The model gave no action"));
        }
        String why = text(input, "why");
        return new Decision(plan, current, action, input, why, null);
    }

    private static List<PlanStep> steps(JsonObject in) {
        List<PlanStep> out = new ArrayList<>();
        JsonElement e = in.get("steps");
        if (e == null || !e.isJsonArray()) {
            return out;
        }
        JsonArray arr = e.getAsJsonArray();
        for (int i = 0; i < arr.size() && out.size() < 16; i++) {
            if (!arr.get(i).isJsonObject()) {
                continue;
            }
            JsonObject s = arr.get(i).getAsJsonObject();
            String label = text(s, "label");
            if (label != null && !label.isBlank()) {
                out.add(new PlanStep(clip(label, 60), clipOrNull(text(s, "detail"), 80), text(s, "icon")));
            }
        }
        return out;
    }

    static @Nullable String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    static String clip(String s, int max) {
        String one = s.replace('\n', ' ').trim();
        return one.length() <= max ? one : one.substring(0, max - 1) + "\u2026";
    }

    private static @Nullable String clipOrNull(@Nullable String s, int max) {
        return s == null || s.isBlank() ? null : clip(s, max);
    }
}
