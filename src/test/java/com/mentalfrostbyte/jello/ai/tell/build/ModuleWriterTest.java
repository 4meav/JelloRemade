package com.mentalfrostbyte.jello.ai.tell.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.ModelReply;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellModels;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The retry loop and the steps, with a fake model that plays back answers and the stub engine. */
class ModuleWriterTest {
    static final String REQUEST = "When my health drops below 6, eat a golden apple. Not while a menu is open.";
    static final String AUTO_APPLE = """
            module "Auto Apple" in Player

            setting below = slider(6, 1, 19)

            on health.changed {
              if player.health >= below: stop
              if screen.open: stop
              inventory.eat("golden_apple")
            }""";
    static final String BROKEN = AUTO_APPLE.replace("inventory.eat(\"golden_apple\")", "inventory.eat(golden apple)");

    /** Plays back answers in order and keeps every call it got. */
    static class FakeModel implements ModuleWriter.Model {
        final Deque<Object> answers = new ArrayDeque<>();
        final List<ModelCall> calls = new ArrayList<>();

        FakeModel then(Object answer) {
            this.answers.add(answer);
            return this;
        }

        @Override
        public TellJello.Called call(ModelCall call) throws TellFailure {
            this.calls.add(call);
            Object next = this.answers.poll();
            if (next instanceof TellFailure failure) {
                throw failure;
            }
            ModelReply reply = next instanceof ModelReply r ? r : text("```jello\n" + next + "\n```");
            if (call.onText() != null && !reply.text().isEmpty()) {
                call.onText().accept(reply.text().substring(0, reply.text().length() / 2));
                call.onText().accept(reply.text());
            }
            return new TellJello.Called(reply, new TellModels.Cost(0.002, true), TellProvider.ANTHROPIC, "claude-opus-5-5");
        }
    }

    static ModelReply text(String text) {
        return new ModelReply("end_turn", List.of(), text, ModelReply.Usage.NONE, "claude-opus-5-5");
    }

    static ModelReply plan(String name, String category, JsonObject missing) {
        JsonObject input = new JsonObject();
        input.addProperty("name", name);
        input.addProperty("category", category);
        input.add("words", array("health", "below 6", "golden apple", "Not while a menu is open"));
        input.add("hooks", array("Health changes", "Screen open", "Eat item"));
        input.add("when", array("Health changes"));
        input.add("if", array("Health below 6", "No menu open"));
        input.add("do", array("Eat a golden apple"));
        if (missing != null) {
            input.add("missing", missing);
        }
        return new ModelReply("tool_use", List.of(new ModelReply.ToolCall("t1", ModulePrompt.PLAN_TOOL, input)), "",
                ModelReply.Usage.NONE, "claude-opus-5-5");
    }

    static ModelReply autoApplePlan() {
        return plan("Auto Apple", "player", null);
    }

    static JsonArray array(String... values) {
        JsonArray a = new JsonArray();
        for (String v : values) {
            a.add(v);
        }
        return a;
    }

    static BuildRun run() {
        long[] now = {0};
        return new BuildRun(() -> now[0] += 10);
    }

    static ModuleWriter writer(FakeModel model, StubModuleEngine engine) {
        return new ModuleWriter(model, engine, Runnable::run);
    }

    @Test
    void theMockupSentenceBuildsAutoAppleSavedAndOff() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(AUTO_APPLE);
        StubModuleEngine engine = new StubModuleEngine();
        BuildRun run = run();
        ModuleWriter.Result result = writer(model, engine).build(run, REQUEST, null);

        assertEquals(BuildRun.Outcome.READY, run.outcome());
        for (BuildRun.Step step : BuildRun.Step.values()) {
            assertEquals(BuildRun.Status.DONE, run.status(step), step.name());
        }
        assertEquals(2, model.calls.size(), "one plan, one script");
        assertNotNull(engine.installed("Auto Apple"));
        assertFalse(engine.isOn("Auto Apple"), "saved, off until the player switches it on");

        ModuleEngine.Summary summary = result.summary();
        assertNotNull(summary);
        assertEquals("Auto Apple", summary.name());
        assertEquals("Player", summary.category());
        assertEquals(List.of(ModuleEngine.Kind.WHEN, ModuleEngine.Kind.IF, ModuleEngine.Kind.IF, ModuleEngine.Kind.DO,
                ModuleEngine.Kind.SETTING), summary.blocks().stream().map(ModuleEngine.Block::kind).toList());
        assertEquals("Health is below 6", summary.blocks().get(1).text());
        assertEquals("No menu is open", summary.blocks().get(2).text());
        assertEquals("Eat a golden apple from your hotbar or inventory", summary.blocks().get(3).text());
        assertEquals("6 · 3 hearts", summary.settings().get(0).shown());
        assertTrue(result.test().allPassed());
        assertEquals(3, result.test().outcomes().size());

        // The step rows read as on the board.
        List<String> details = details(run);
        assertTrue(details.contains("health · below 6 · golden apple · Not while a menu is open"), details.toString());
        assertTrue(details.contains("Health changes · Screen open · Eat item"));
        assertTrue(details.contains("Health below 6 · No menu open"));
        assertTrue(details.contains("Jello script · 9 lines · 1 setting"));
        assertTrue(details.contains("3 of 3 passed"));
        assertTrue(details.contains("In Player · off until you switch it on"));
    }

    @Test
    void theScriptStreamsIntoTheRunBeforeItIsChecked() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(AUTO_APPLE);
        BuildRun run = run();
        writer(model, new StubModuleEngine()).build(run, REQUEST, null);
        List<String> scripts = run.events().stream().map(BuildRun.Timed::event)
                .filter(e -> e instanceof BuildRun.Event.Scripted).map(e -> ((BuildRun.Event.Scripted) e).script()).toList();
        assertTrue(scripts.size() >= 2, "partial text, then the whole script");
        assertTrue(scripts.get(0).length() < AUTO_APPLE.length());
        assertEquals(AUTO_APPLE, scripts.get(scripts.size() - 1));
        int firstCheck = indexOf(run, BuildRun.Event.Checked.class);
        int lastScript = lastIndexOf(run, BuildRun.Event.Scripted.class);
        assertTrue(lastScript < firstCheck);
    }

    @Test
    void checkProblemsGoBackToTheModelAndTheFixPasses() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(BROKEN).then(AUTO_APPLE);
        BuildRun run = run();
        writer(model, new StubModuleEngine()).build(run, REQUEST, null);

        assertEquals(BuildRun.Outcome.READY, run.outcome());
        assertEquals(3, model.calls.size());
        List<ModelCall.Turn> fixTurns = model.calls.get(2).turns();
        assertEquals(3, fixTurns.size(), "write, the broken script, the problems");
        assertFalse(fixTurns.get(1).user());
        assertTrue(fixTurns.get(1).text().contains("inventory.eat(golden apple)"));
        assertTrue(fixTurns.get(2).text().contains("Line 8: eat needs an item in quotes"), fixTurns.get(2).text());
        assertTrue(details(run).contains("Fixing 1 problem · try 2 of 3"));
    }

    @Test
    void aScriptThatStillFailsAfterTwoRetriesEndsTheBuildWithNothingInstalled() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(BROKEN).then(BROKEN).then(BROKEN).then(AUTO_APPLE);
        StubModuleEngine engine = new StubModuleEngine();
        BuildRun run = run();
        writer(model, engine).build(run, REQUEST, null);

        assertEquals(BuildRun.Outcome.CHECK_FAILED, run.outcome());
        assertEquals(BuildRun.Status.FAILED, run.status(BuildRun.Step.CHECK));
        assertEquals(BuildRun.Status.PENDING, run.status(BuildRun.Step.TEST));
        assertEquals(4, model.calls.size(), "a plan and three scripts, never a fourth");
        assertEquals(1, model.answers.size());
        assertNull(engine.installed("Auto Apple"));
        assertTrue(details(run).contains("Still 1 problem after 3 tries"));
    }

    @Test
    void aPartJelloHasNoHookForStopsAtHooksAndSaysWhichPart() {
        FakeModel model = new FakeModel().then(plan("Face Nearby Players", "Combat", missing("nothing turns your view")));
        BuildRun run = run();
        ModuleWriter.Result result = writer(model, new StubModuleEngine()).build(run, "When a player comes near, turn to face them.", null);

        assertEquals(BuildRun.Outcome.CANT_BUILD, run.outcome());
        assertEquals(BuildRun.Status.SHORT, run.status(BuildRun.Step.HOOKS));
        assertEquals(1, model.calls.size(), "nothing written");
        assertEquals("Jello can't aim yet", result.plan().missing().reason());
        assertTrue(details(run).get(details(run).size() - 1).endsWith(" · nothing turns your view"));

        // A model that left the few words out: the reason stands in.
        BuildRun without = run();
        writer(new FakeModel().then(plan("Face Nearby Players", "Combat", missing(""))), new StubModuleEngine())
                .build(without, "When a player comes near, turn to face them.", null);
        assertTrue(details(without).get(details(without).size() - 1).endsWith(" · Jello can't aim yet"));
    }

    static JsonObject missing(String gap) {
        JsonObject missing = new JsonObject();
        missing.addProperty("part", "Turn to face them");
        missing.addProperty("kind", "do");
        missing.addProperty("reason", "Jello can't aim yet");
        missing.addProperty("gap", gap);
        missing.addProperty("rest", gap.isEmpty() ? "" : "Tell me when a player comes near");
        missing.addProperty("answer", "Jello can't aim yet. I can tell you when a player comes near.");
        return missing;
    }

    @Test
    void theServersRulesBlockItAtTheCheckWithALock() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(AUTO_APPLE.replace("inventory.eat(\"golden_apple\")", "player.fly()"));
        StubModuleEngine engine = new StubModuleEngine();
        engine.block("player.fly");
        BuildRun run = run();
        writer(model, engine).build(run, REQUEST, null);

        assertEquals(BuildRun.Outcome.NOT_ALLOWED, run.outcome());
        assertEquals(BuildRun.Status.LOCKED, run.status(BuildRun.Step.CHECK));
        assertEquals(2, model.calls.size(), "a rule isn't a problem to fix");
        assertTrue(details(run).contains("MCC Island's rules ban flying"));
        assertNull(engine.installed("Auto Apple"), "kept only when the player asks");
    }

    @Test
    void aModelFailureEndsTheBuildAtTheStepItHappenedIn() {
        TellFailure timeout = TellFailure.timeout("Anthropic");
        FakeModel model = new FakeModel().then(autoApplePlan()).then(timeout);
        BuildRun run = run();
        writer(model, new StubModuleEngine()).build(run, REQUEST, null);

        assertEquals(BuildRun.Outcome.MODEL_FAILED, run.outcome());
        assertEquals(BuildRun.Status.FAILED, run.status(BuildRun.Step.WRITE));
        BuildRun.Event.Ended ended = (BuildRun.Event.Ended) run.events().get(run.events().size() - 1).event();
        assertSame(timeout, ended.failure());
        assertTrue(details(run).contains("Anthropic took too long to answer"));
    }

    @Test
    void everyRequestsCostIsCounted() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(BROKEN).then(AUTO_APPLE);
        BuildRun run = run();
        writer(model, new StubModuleEngine()).build(run, REQUEST, null);
        assertEquals(3, run.events().stream().filter(t -> t.event() instanceof BuildRun.Event.Spent).count());
    }

    @Test
    void aChangeSendsTheCurrentScriptWithTheChange() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(AUTO_APPLE.replace("slider(6, 1, 19)", "slider(8, 1, 19)"));
        BuildRun run = run();
        ModulePlan before = ModuleWriter.plan(autoApplePlan());
        writer(model, new StubModuleEngine()).build(run, "Make it 4 hearts", new ModuleWriter.Previous(AUTO_APPLE, before));

        assertEquals(BuildRun.Outcome.READY, run.outcome());
        String planTurn = model.calls.get(0).turns().get(0).text();
        assertTrue(planTurn.contains("<change>Make it 4 hearts</change>"));
        assertTrue(planTurn.contains("inventory.eat(\"golden_apple\")"));
        assertTrue(model.calls.get(1).turns().get(0).text().contains("Change this script"));
    }

    @Test
    void aNewModuleGoesInTheCategoryItWasOpenedFor() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(BROKEN).then(AUTO_APPLE);
        BuildRun run = run();
        ModuleWriter.Result result = writer(model, new StubModuleEngine()).build(run, REQUEST, null, "Combat");

        assertEquals(BuildRun.Outcome.READY, run.outcome());
        assertTrue(model.calls.get(0).turns().get(0).text().endsWith("\nIts category is Combat."));
        assertTrue(model.calls.get(1).turns().get(0).text().contains("Category: Combat"), "the plan said Player");
        assertEquals("Combat", result.plan().category());
        assertEquals(AUTO_APPLE.replace("in Player", "in Combat"), result.script(), "only the header changes");
    }

    @Test
    void aChangeLeavesTheModuleInItsCategory() {
        FakeModel model = new FakeModel().then(autoApplePlan()).then(AUTO_APPLE);
        ModulePlan before = ModuleWriter.plan(autoApplePlan());
        ModuleWriter.Result result = writer(model, new StubModuleEngine()).build(run(), "Make it 4 hearts",
                new ModuleWriter.Previous(AUTO_APPLE, before), "Combat");
        assertFalse(model.calls.get(0).turns().get(0).text().contains("Its category is"));
        assertEquals(AUTO_APPLE, result.script());
    }

    @Test
    void aCancelledBuildStopsWithoutEndingTheRun() {
        BuildRun run = run();
        FakeModel model = new FakeModel() {
            @Override
            public TellJello.Called call(ModelCall call) throws TellFailure {
                run.cancel();
                return super.call(call);
            }
        }.then(autoApplePlan()).then(AUTO_APPLE);
        writer(model, new StubModuleEngine()).build(run, REQUEST, null);
        assertNull(run.outcome());
        assertEquals(1, model.calls.size());
    }

    static List<String> details(BuildRun run) {
        return run.events().stream().map(BuildRun.Timed::event).filter(e -> e instanceof BuildRun.Event.StepChanged)
                .map(e -> ((BuildRun.Event.StepChanged) e).detail()).filter(d -> !d.isEmpty()).toList();
    }

    static int indexOf(BuildRun run, Class<?> type) {
        List<BuildRun.Timed> events = run.events();
        for (int i = 0; i < events.size(); i++) {
            if (type.isInstance(events.get(i).event())) {
                return i;
            }
        }
        return -1;
    }

    static int lastIndexOf(BuildRun run, Class<?> type) {
        List<BuildRun.Timed> events = run.events();
        for (int i = events.size() - 1; i >= 0; i--) {
            if (type.isInstance(events.get(i).event())) {
                return i;
            }
        }
        return -1;
    }
}
