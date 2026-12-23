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
import java.util.Locale;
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
    public record PlanStep(String label, @Nullable String detail, @Nullable String icon) {
    }

    /**
     * The plan worked out before the start, for the Tell Jello card (boards G3 and G4): PLANNING while the model
     * thinks, READY with its steps and estimate, FAILED with why. The goal that runs starts from it.
     */
    public record Preview(State state, List<PlanStep> steps, int lowMinutes, int highMinutes, String model,
                          double dollars, boolean costKnown, @Nullable String error) {
        public enum State {
            PLANNING, READY, FAILED
        }

        public Preview {
            steps = List.copyOf(steps);
        }
    }

    /** The planning call's words after the state: plan only, the whole way. */
    static final String PLAN_FIRST = "\n\nThis is the planning call before the start: the player sees your plan and "
            + "presses Run. Call plan once, with every step from now to the end, current 0 and minutes_low and "
            + "minutes_high; call no action.";
    private static final java.util.Map<String, Preview> PREVIEWS = new java.util.concurrent.ConcurrentHashMap<>();

    private static String key(com.mentalfrostbyte.jello.ai.api.JobSpec.Goal goal) {
        return goal.task() + "|" + goal.item() + "|" + goal.count();
    }

    /**
     * The plan for {@code goal} before it runs: asked for once (the first call starts it), then the same answer.
     * Null when the model doesn't plan this goal (no task, or Tell Jello can't be asked). Client thread.
     */
    public static @Nullable Preview preview(com.mentalfrostbyte.jello.ai.api.JobSpec.Goal goal) {
        String key = key(goal);
        Preview known = PREVIEWS.get(key);
        if (known != null || goal.task() == null || !ready()) {
            return known;
        }
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        if (PREVIEWS.size() > 8) {
            PREVIEWS.clear();
        }
        int have = goal.item().isEmpty() ? 0 : Workbench.count(player.getInventory(), goal.item());
        String sight = GoalSight.sight(goal, have, List.of(), 0, List.of(), 0, null) + PLAN_FIRST;
        Preview planning = new Preview(Preview.State.PLANNING, List.of(), 0, 0, "", 0, true, null);
        PREVIEWS.put(key, planning);
        GoalSight.Loaded build = GoalSight.loaded();
        WORKER.submit(() -> PREVIEWS.put(key, plan(sight, build)));
        return planning;
    }

    /** The preview the goal that starts now begins from, or null. */
    static @Nullable Preview previewFor(com.mentalfrostbyte.jello.ai.api.JobSpec.Goal goal) {
        Preview p = PREVIEWS.get(key(goal));
        return p != null && p.state() == Preview.State.READY ? p : null;
    }

    private static Preview plan(String sight, GoalSight.@Nullable Loaded build) {
        ModelCall call = new ModelCall(GoalAgentPrompt.SYSTEM, GoalAgentPrompt.TOOLS, List.of(ModelCall.Turn.user(sight)),
                MAX_TOKENS, null);
        try {
            TellJello.Called called = brain.call(call);
            List<PlanStep> steps = null;
            int low = 0;
            int high = 0;
            for (ModelReply.ToolCall c : called.reply().calls()) {
                if (c.name().equals(GoalAgentPrompt.PLAN) && c.input() != null) {
                    steps = named(steps(c.input()), build);
                    low = Math.max(0, GoalActs.num(c.input(), "minutes_low", 0));
                    high = Math.max(low, GoalActs.num(c.input(), "minutes_high", 0));
                    break;
                }
            }
            String model = modelName(called.model());
            LOGGER.info("[goal agent] planned before the start ({}, ${}): {} steps", model,
                    String.format(java.util.Locale.ROOT, "%.4f", called.cost().dollars()), steps == null ? 0 : steps.size());
            if (steps == null || steps.isEmpty()) {
                return new Preview(Preview.State.FAILED, List.of(), 0, 0, model, called.cost().dollars(), called.cost().known(),
                        JelloText.t("ai.agent.noPlan", "The model wrote no steps; it plans as it goes once it runs"));
            }
            return new Preview(Preview.State.READY, steps, low, high, model, called.cost().dollars(), called.cost().known(), null);
        } catch (TellFailure f) {
            return new Preview(Preview.State.FAILED, List.of(), 0, 0, "", 0, true, f.title());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Preview(Preview.State.FAILED, List.of(), 0, 0, "", 0, true,
                    JelloText.t("ai.agent.noAnswer", "The model didn't answer"));
        } catch (RuntimeException e) {
            return new Preview(Preview.State.FAILED, List.of(), 0, 0, "", 0, true,
                    JelloText.t("ai.agent.noAnswer", "The model didn't answer"));
        }
    }

    /**
     * The icon beside a step: the model's item id when the game has it, else one guessed from the words (a portal is
     * obsidian), else the goal's item, else a map. Client side (reads the item registry).
     */
    public static String icon(PlanStep step, String goalItem) {
        String asked = step.icon();
        if (asked != null && !asked.isBlank()) {
            String id = asked.contains(":") ? asked : "minecraft:" + asked;
            net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
            if (key != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(key)) {
                return id;
            }
        }
        String words = (step.label() + " " + java.util.Objects.requireNonNullElse(step.detail(), "")).toLowerCase(java.util.Locale.ROOT);
        String[][] guesses = {{"portal", "minecraft:obsidian"}, {"nether", "minecraft:netherrack"}, {"log off", "minecraft:oak_door"},
                {"chest", "minecraft:chest"}, {"smelt", "minecraft:furnace"}, {"craft", "minecraft:crafting_table"},
                {"eat", "minecraft:cooked_beef"}, {"food", "minecraft:cooked_beef"}, {"trade", "minecraft:emerald"},
                {"bag", "minecraft:bundle"}, {"home", "minecraft:red_bed"}, {"explore", "minecraft:map"}};
        for (String[] g : guesses) {
            if (words.contains(g[0])) {
                return g[1];
            }
        }
        return goalItem.isEmpty() ? "minecraft:map" : goalItem;
    }

    /** A model id as the player reads it: "claude-haiku-5-5" is "Haiku 5.5". */
    public static String modelName(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        for (com.mentalfrostbyte.jello.ai.tell.TellModels.Model m : com.mentalfrostbyte.jello.ai.tell.TellModels.ALL) {
            if (id.startsWith(m.id())) {
                return m.name();
            }
        }
        return id;
    }

    /** Counts the planning call before the start toward this goal's calls and cost. */
    void counted(Preview p) {
        this.calls++;
        this.dollars += p.dollars();
        this.costKnown &= p.costKnown();
        this.model = p.model();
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

    /** The Hub's Planner row. */
    com.mentalfrostbyte.jello.ai.api.AiStatus.Planner planner() {
        synchronized (this) {
            return new com.mentalfrostbyte.jello.ai.api.AiStatus.Planner(modelName(this.model), this.calls, this.dollars,
                    this.costKnown, this.waiting());
        }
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
            Decision d = f.get();
            return d.plan() == null ? d : new Decision(named(d.plan(), GoalSight.loaded()), d.current(), d.action(), d.input(), d.why(), d.error());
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

    /** The step that builds the loaded schematic says which and where, however the model put it (board P8). */
    static List<PlanStep> named(List<PlanStep> steps, GoalSight.@Nullable Loaded build) {
        if (build == null) {
            return steps;
        }
        String name = build.name().toLowerCase(Locale.ROOT);
        List<PlanStep> out = new ArrayList<>(steps);
        out.replaceAll(s -> {
            String label = s.label().toLowerCase(Locale.ROOT);
            return s.icon() != null && s.icon().endsWith("writable_book")
                    || label.startsWith("build") && (label.contains(name) || label.contains("schematic")) ? build.step() : s;
        });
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
