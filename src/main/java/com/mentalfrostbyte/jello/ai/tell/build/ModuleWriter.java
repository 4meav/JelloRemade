package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.ModelReply;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;

/**
 * Writes one module from a request, as the steps of a {@link BuildRun}: understand it ({@code plan_module}), pick the
 * hooks and rules, write the script (streamed into the code panel), check it, test it in the sandbox, and save it off.
 * Problems from the check and failed tests go back to the model, at most {@link #RETRIES} times. Blocks: run it on a
 * worker thread.
 */
public final class ModuleWriter {
    /** Fixes after the first script: three scripts at most. */
    public static final int RETRIES = 2;

    /** Sends one call through Tell Jello's provider and counts its cost ({@link TellJello#call}). */
    @FunctionalInterface
    public interface Model {
        TellJello.Called call(ModelCall call) throws TellFailure, InterruptedException;
    }

    /** The module being changed: its script and what was understood last time. */
    public record Previous(String script, ModulePlan plan) {
    }

    /** What a build left: the plan, the last script, its summary and tests (null where it didn't get that far). */
    public record Result(@Nullable ModulePlan plan, @Nullable String script, ModuleEngine.@Nullable Summary summary,
                         ModuleEngine.@Nullable TestRun test) {
    }

    private final Model model;
    private final ModuleEngine engine;
    private final Executor client;

    /** {@code client} runs installing on the client thread. */
    public ModuleWriter(Model model, ModuleEngine engine, Executor client) {
        this.model = model;
        this.engine = engine;
        this.client = client;
    }

    /** Builds {@code request} into {@code run}; {@code previous} when it changes an earlier module. */
    public Result build(BuildRun run, String request, @Nullable Previous previous) {
        return this.build(run, request, previous, null);
    }

    /**
     * The same, for a module that goes in {@code category} whatever the model picks; null leaves it to the model. A
     * change leaves the module where it is.
     */
    public Result build(BuildRun run, String request, @Nullable Previous previous, @Nullable String category) {
        Attempt a = new Attempt(run, previous == null ? category : null);
        try {
            this.steps(a, request, previous);
        } catch (TellFailure failure) {
            if (!run.cancelled() && run.outcome() == null) {
                BuildRun.Step step = run.activeStep();
                if (step != null) {
                    run.fail(step, BuildRun.Status.FAILED, failure.title(), BuildRun.Outcome.MODEL_FAILED, failure);
                } else {
                    run.stop(failure);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Cancelled e) {
            // The player closed the screen or sent a change; that run is no longer shown.
        }
        return new Result(a.plan, a.script, a.summary, a.test);
    }

    private void steps(Attempt a, String request, @Nullable Previous previous) throws TellFailure, InterruptedException {
        BuildRun run = a.run;
        String system = ModulePrompt.system(this.engine.catalogue());

        // 1 · Understanding your idea
        a.step(BuildRun.Step.UNDERSTAND, "");
        TellJello.Called planned = this.call(a, BuildRun.Ask.PLAN, ModulePrompt.plan(system, request,
                previous == null ? null : previous.script(), a.category));
        ModulePlan plan = plan(planned.reply());
        if (plan == null) {
            throw TellFailure.unreadable();
        }
        if (a.category != null) {
            plan = plan.in(a.category);
        }
        a.plan = plan;
        run.plan(plan);
        run.done(BuildRun.Step.UNDERSTAND, join(plan.words().isEmpty() ? List.of(plan.name()) : plan.words()));

        // 2 · Choosing Jello hooks: a part Jello has no hook for ends it here, saying which part.
        a.step(BuildRun.Step.HOOKS, "");
        if (plan.missing() != null) {
            String found = join(plan.hooks());
            String gap = plan.missing().gap().isEmpty() ? plan.missing().reason() : plan.missing().gap();
            run.fail(BuildRun.Step.HOOKS, BuildRun.Status.SHORT, found.isEmpty() ? gap : found + " · " + gap,
                    BuildRun.Outcome.CANT_BUILD, null);
            return;
        }
        run.done(BuildRun.Step.HOOKS, join(plan.hooks()));

        // 3 · Adding the rules
        a.step(BuildRun.Step.RULES, "");
        run.done(BuildRun.Step.RULES, plan.rules().isEmpty()
                ? JelloText.t("ai.build.step.noRules", "No conditions") : join(plan.rules()));

        // 4 · Writing the script
        a.step(BuildRun.Step.WRITE, "");
        List<ModelCall.Turn> turns = new ArrayList<>();
        turns.add(ModelCall.Turn.user(ModulePrompt.writeTurn(request, plan, previous == null ? null : previous.script())));
        String script = this.write(a, system, turns, 1);
        run.done(BuildRun.Step.WRITE, written(script));

        // 5 · Checking safety: problems go back to the model.
        a.step(BuildRun.Step.CHECK, JelloText.t("ai.build.step.checking", "Jello hooks only…"));
        int attempt = 1;
        ModuleEngine.Check check;
        while (true) {
            check = this.engine.check(script);
            run.checked(check, attempt);
            a.summary = check.summary();
            // A script with problems is fixed first: "Keep it, off" saves the script, so it must check.
            if (check.blocked() != null && check.problems().isEmpty()) {
                run.fail(BuildRun.Step.CHECK, BuildRun.Status.LOCKED, check.blocked().rule(), BuildRun.Outcome.NOT_ALLOWED, null);
                return;
            }
            if (check.passed()) {
                break;
            }
            int problems = Math.max(1, check.problems().size());
            if (attempt > RETRIES) {
                run.fail(BuildRun.Step.CHECK, BuildRun.Status.FAILED, problemsLeft(problems, attempt),
                        BuildRun.Outcome.CHECK_FAILED, null);
                return;
            }
            attempt++;
            run.detail(BuildRun.Step.CHECK, fixing(problems, attempt));
            script = this.fix(a, system, turns, script, check.problems(), List.of(), attempt);
        }
        run.done(BuildRun.Step.CHECK, JelloText.t("ai.build.step.safe",
                "Jello hooks only · No files, network or programs · Allowed here"));

        // 6 · Testing in a sandbox: failed tests go back to the model too, within the same tries.
        List<ModuleEngine.Scenario> scenarios = new ArrayList<>(this.engine.defaultScenarios(script));
        for (ModuleEngine.Scenario extra : plan.tests()) {
            if (scenarios.stream().noneMatch(s -> s.given().equalsIgnoreCase(extra.given()))) {
                scenarios.add(extra);
            }
        }
        a.step(BuildRun.Step.TEST, JelloText.t("ai.build.step.running", "Running {0} tests…", scenarios.size()));
        ModuleEngine.TestRun test;
        while (true) {
            test = this.engine.test(script, scenarios);
            a.test = test;
            run.tested(test);
            if (test.allPassed() || scenarios.isEmpty()) {
                break;
            }
            List<ModuleEngine.Outcome> failed = test.outcomes().stream().filter(o -> !o.passed()).toList();
            if (attempt > RETRIES) {
                run.fail(BuildRun.Step.TEST, BuildRun.Status.FAILED, JelloText.t("ai.build.step.testsLeft",
                        "{0} of {1} tests still fail after {2} tries", failed.size(), test.outcomes().size(), attempt),
                        BuildRun.Outcome.CHECK_FAILED, null);
                return;
            }
            attempt++;
            run.detail(BuildRun.Step.TEST, JelloText.t("ai.build.step.fixingTests", "Fixing {0} failed tests · try {1} of {2}",
                    failed.size(), attempt, RETRIES + 1));
            script = this.fix(a, system, turns, script, List.of(), failed, attempt);
            check = this.engine.check(script);
            run.checked(check, attempt);
            a.summary = check.summary();
            if (check.blocked() != null && check.problems().isEmpty()) {
                run.fail(BuildRun.Step.TEST, BuildRun.Status.LOCKED, check.blocked().rule(), BuildRun.Outcome.NOT_ALLOWED, null);
                return;
            }
            if (!check.passed()) {
                run.fail(BuildRun.Step.TEST, BuildRun.Status.FAILED, problemsLeft(Math.max(1, check.problems().size()), attempt),
                        BuildRun.Outcome.CHECK_FAILED, null);
                return;
            }
        }
        run.done(BuildRun.Step.TEST, JelloText.t("ai.build.step.passed", "{0} of {1} passed", test.passed(), test.outcomes().size()));

        // 7 · Ready: saved, off until the player switches it on.
        a.step(BuildRun.Step.READY, "");
        String finalScript = script;
        ModuleEngine.Installed installed;
        try {
            installed = CompletableFuture.supplyAsync(() -> {
                try {
                    return this.engine.install(finalScript);
                } catch (ModuleEngine.EngineException e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            }, this.client).get();
        } catch (ExecutionException e) {
            String why = e.getCause() != null && e.getCause().getMessage() != null ? e.getCause().getMessage() : "";
            run.fail(BuildRun.Step.READY, BuildRun.Status.FAILED, why, BuildRun.Outcome.NOT_SAVED, null);
            return;
        }
        a.check();
        run.ready(JelloText.t("ai.build.step.ready", "In {0} · off until you switch it on",
                ModulePlan.categoryName(installed.category())), installed);
    }

    /** Writes the script for {@code turns}, streaming it into the run as try {@code attempt}. */
    private String write(Attempt a, String system, List<ModelCall.Turn> turns, int attempt) throws TellFailure, InterruptedException {
        BuildRun.Ask ask = attempt == 1 ? BuildRun.Ask.SCRIPT : BuildRun.Ask.FIX;
        TellJello.Called written = this.call(a, ask, ModulePrompt.write(system, turns, text -> {
            if (!a.run.cancelled() && a.run.outcome() == null) {
                a.run.script(a.placed(ModulePrompt.script(text)), attempt);
            }
        }));
        String script = a.placed(ModulePrompt.script(written.reply().text()));
        if (script.isBlank()) {
            throw TellFailure.unreadable();
        }
        a.run.script(script, attempt);
        a.script = script;
        turns.add(ModelCall.Turn.model("```jello\n" + script + "\n```"));
        return script;
    }

    private String fix(Attempt a, String system, List<ModelCall.Turn> turns, String script, List<ModuleEngine.Problem> problems,
                       List<ModuleEngine.Outcome> failed, int attempt) throws TellFailure, InterruptedException {
        turns.add(ModelCall.Turn.user(ModulePrompt.fixTurn(problems, failed)));
        return this.write(a, system, turns, attempt);
    }

    private TellJello.Called call(Attempt a, BuildRun.Ask ask, ModelCall call) throws TellFailure, InterruptedException {
        a.check();
        TellJello.Called called = this.model.call(call.onSent((service, model) -> a.run.sent(ask, call.turns(), service, model)));
        a.run.spent(called.cost().dollars(), called.cost().known());
        a.check();
        return called;
    }

    static @Nullable ModulePlan plan(ModelReply reply) {
        for (ModelReply.ToolCall call : reply.calls()) {
            if (ModulePrompt.PLAN_TOOL.equals(call.name())) {
                return ModulePlan.read(call.input());
            }
        }
        return null;
    }

    static int lines(String script) {
        return (int) script.lines().count();
    }

    /** "Jello script · 9 lines · 1 setting". */
    private static String written(String script) {
        String text = JelloText.t("ai.build.step.lines", "Jello script · {0} lines", lines(script));
        long settings = script.lines().filter(l -> l.startsWith("setting ")).count();
        if (settings == 0) {
            return text;
        }
        return text + " · " + (settings == 1 ? JelloText.t("ai.build.step.oneSetting", "1 setting")
                : JelloText.t("ai.build.step.settings", "{0} settings", settings));
    }

    private static String join(List<String> parts) {
        return String.join(" · ", parts);
    }

    private static String fixing(int problems, int attempt) {
        return problems == 1
                ? JelloText.t("ai.build.step.fixingOne", "Fixing 1 problem · try {0} of {1}", attempt, RETRIES + 1)
                : JelloText.t("ai.build.step.fixing", "Fixing {0} problems · try {1} of {2}", problems, attempt, RETRIES + 1);
    }

    private static String problemsLeft(int problems, int tries) {
        return problems == 1
                ? JelloText.t("ai.build.step.leftOne", "Still 1 problem after {0} tries", tries)
                : JelloText.t("ai.build.step.left", "Still {0} problems after {1} tries", problems, tries);
    }

    /** One build's progress, and where it stopped. */
    private static final class Attempt {
        final BuildRun run;
        /** Where a new module goes whatever the model says, or null when the model picks. */
        final @Nullable String category;
        @Nullable ModulePlan plan;
        @Nullable String script;
        ModuleEngine.@Nullable Summary summary;
        ModuleEngine.@Nullable TestRun test;

        Attempt(BuildRun run, @Nullable String category) {
            this.run = run;
            this.category = category;
        }

        String placed(String script) {
            return this.category == null ? script : ModulePrompt.inCategory(script, this.category);
        }

        void step(BuildRun.Step step, String detail) {
            this.check();
            this.run.start(step, detail);
        }

        void check() {
            if (this.run.cancelled()) {
                throw new Cancelled();
            }
        }
    }

    private static final class Cancelled extends RuntimeException {
        Cancelled() {
            super(null, null, false, false);
        }
    }
}
