package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The step state machine and the pacer that shows it. */
class BuildRunTest {
    private long now;

    private BuildRun run() {
        this.now = 0;
        return new BuildRun(() -> this.now);
    }

    private static void through(BuildRun run, BuildRun.Step last) {
        for (BuildRun.Step step : BuildRun.Step.values()) {
            run.start(step, "");
            if (step == last) {
                return;
            }
            run.done(step, "");
        }
    }

    @Test
    void stepsRunInOrderAndEachStartsOnce() {
        BuildRun run = this.run();
        assertThrows(IllegalStateException.class, () -> run.start(BuildRun.Step.HOOKS, ""), "before Understanding is done");
        run.start(BuildRun.Step.UNDERSTAND, "");
        assertThrows(IllegalStateException.class, () -> run.start(BuildRun.Step.UNDERSTAND, ""));
        assertThrows(IllegalStateException.class, () -> run.start(BuildRun.Step.HOOKS, ""), "Understanding is still active");
        assertThrows(IllegalStateException.class, () -> run.done(BuildRun.Step.HOOKS, ""), "Hooks isn't active");
        run.done(BuildRun.Step.UNDERSTAND, "health");
        run.start(BuildRun.Step.HOOKS, "");
        assertEquals(BuildRun.Step.HOOKS, run.activeStep());
        assertEquals(BuildRun.Status.DONE, run.status(BuildRun.Step.UNDERSTAND));
        assertNull(run.outcome());
    }

    @Test
    void readyEndsTheBuildAndNothingMoreHappens() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.READY);
        assertThrows(IllegalStateException.class, () -> run.done(BuildRun.Step.READY, ""), "Ready ends with ready()");
        run.ready("In Player", new ModuleEngine.Installed("Auto Apple", "Player"));
        assertEquals(BuildRun.Outcome.READY, run.outcome());
        assertThrows(IllegalStateException.class, () -> run.script("x", 1));
        assertThrows(IllegalStateException.class, () -> run.stop(TellFailure.unreadable()));
        run.spent(0.001, true); // the answer that ended it still counts
    }

    @Test
    void aFailureMarksItsStepAndLeavesTheRestPending() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.CHECK);
        assertThrows(IllegalArgumentException.class, () -> run.fail(BuildRun.Step.CHECK, BuildRun.Status.DONE, "", BuildRun.Outcome.CHECK_FAILED, null));
        run.fail(BuildRun.Step.CHECK, BuildRun.Status.LOCKED, "This server’s rules turn off flying", BuildRun.Outcome.NOT_ALLOWED, null);
        assertEquals(BuildRun.Outcome.NOT_ALLOWED, run.outcome());
        assertEquals(BuildRun.Status.LOCKED, run.status(BuildRun.Step.CHECK));
        assertEquals(BuildRun.Status.PENDING, run.status(BuildRun.Step.TEST));
        assertNull(run.activeStep());
        assertThrows(IllegalStateException.class, () -> run.start(BuildRun.Step.TEST, ""));
    }

    @Test
    void stopBeforeAnyStepIsAModelFailure() {
        BuildRun run = this.run();
        run.stop(TellFailure.unreadable());
        assertEquals(BuildRun.Outcome.MODEL_FAILED, run.outcome());
        assertEquals(BuildRun.Status.PENDING, run.status(BuildRun.Step.UNDERSTAND));
    }

    @Test
    void aFastModelStillShowsEachStepForItsMinimum() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.HOOKS);
        run.done(BuildRun.Step.HOOKS, "");
        List<BuildRun.Timed> events = run.events();
        long[] shown = StepPacer.schedule(events);
        // Understanding active at 0, done no sooner than its minimum, Hooks active a beat later.
        assertEquals(0L, shown[0]);
        assertEquals(StepPacer.minimum(BuildRun.Step.UNDERSTAND), shown[1]);
        assertEquals(shown[1] + StepPacer.STEP_GAP_MS, shown[2]);
        assertEquals(shown[2] + StepPacer.minimum(BuildRun.Step.HOOKS), shown[3]);
        assertEquals(1, StepPacer.visible(shown, 10));
        assertEquals(2, StepPacer.visible(shown, shown[1]));
    }

    @Test
    void aSlowModelIsShownWhenItReallyAnswers() {
        BuildRun run = this.run();
        run.start(BuildRun.Step.UNDERSTAND, "");
        this.now = 9000;
        run.done(BuildRun.Step.UNDERSTAND, "");
        long[] shown = StepPacer.schedule(run.events());
        assertEquals(9000L, shown[1]);
    }

    @Test
    void theStepAfterTheScriptWaitsForTheTypingAndAFixTypesAgain() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.WRITE);
        String script = "x".repeat(124); // two seconds at 62 a second
        run.script(script, 1);
        run.done(BuildRun.Step.WRITE, "");
        List<BuildRun.Timed> events = run.events();
        long[] shown = StepPacer.schedule(events);
        int scripted = events.size() - 2;
        assertEquals(shown[scripted] + 2000L, shown[events.size() - 1]);
        assertEquals(62, StepPacer.typed(events, shown, shown[scripted] + 1000L));
        assertEquals(124, StepPacer.typed(events, shown, shown[scripted] + 5000L));

        run.start(BuildRun.Step.CHECK, "");
        run.script("y".repeat(62), 2);
        events = run.events();
        shown = StepPacer.schedule(events);
        long fixShown = shown[events.size() - 1];
        assertEquals(31, StepPacer.typed(events, shown, fixShown + 500L), "the fix types from the top");
    }

    @Test
    void aLongScriptTypesFasterButStillInOrder() {
        assertEquals(StepPacer.CPS, StepPacer.cps(100));
        assertTrue(StepPacer.cps(2000) > StepPacer.CPS);
        assertEquals(2000 / StepPacer.MAX_TYPE_S, StepPacer.cps(2000));
    }

    @Test
    void theUnderstoodWordsStayAWhileBeforeHooksStart() {
        BuildRun run = this.run();
        run.start(BuildRun.Step.UNDERSTAND, "");
        this.now = 1500; // the plan came back late in Understanding's minimum
        run.plan(ModuleWriter.plan(ModuleWriterTest.autoApplePlan()));
        run.done(BuildRun.Step.UNDERSTAND, "");
        long[] shown = StepPacer.schedule(run.events());
        assertEquals(1500L, shown[1]);
        assertEquals(1500L + StepPacer.WORDS_MS, shown[2]);
    }

    @Test
    void theViewShowsOnlyWhatHasComeAndWhenItCame() {
        BuildRun run = this.run();
        run.start(BuildRun.Step.UNDERSTAND, "");
        run.spent(0.002, true);
        run.plan(ModuleWriter.plan(ModuleWriterTest.autoApplePlan()));
        run.done(BuildRun.Step.UNDERSTAND, "health · below 6");
        run.start(BuildRun.Step.HOOKS, "");
        List<BuildRun.Timed> events = run.events();
        long[] shown = StepPacer.schedule(events);

        BuildView early = BuildView.at(events, shown, 100);
        assertEquals(BuildRun.Status.ACTIVE, early.status(BuildRun.Step.UNDERSTAND));
        assertEquals("Auto Apple", early.plan.name());
        assertEquals(1, early.requests);
        assertEquals(BuildView.NEVER, early.activeAt(BuildRun.Step.HOOKS));

        long hooksAt = shown[events.size() - 1];
        BuildView later = BuildView.at(events, shown, hooksAt);
        assertEquals(BuildRun.Status.DONE, later.status(BuildRun.Step.UNDERSTAND));
        assertEquals("health · below 6", later.detail(BuildRun.Step.UNDERSTAND));
        assertEquals(hooksAt, later.activeAt(BuildRun.Step.HOOKS));
        assertEquals(shown[3], later.endAt(BuildRun.Step.UNDERSTAND));
        assertTrue(later.active(BuildRun.Step.HOOKS));
        assertNull(later.outcome);
    }

    @Test
    void theViewTypesTheScriptAndKeepsTheLatestCheck() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.WRITE);
        run.script("x".repeat(62), 1);
        run.done(BuildRun.Step.WRITE, "");
        run.start(BuildRun.Step.CHECK, "");
        ModuleEngine.Check bad = new ModuleEngine.Check(List.of(new ModuleEngine.Problem(1, "no")), null, null);
        run.checked(bad, 1);
        List<BuildRun.Timed> events = run.events();
        long[] shown = StepPacer.schedule(events);
        int scripted = events.size() - 4;
        BuildView half = BuildView.at(events, shown, shown[scripted] + 500L);
        assertEquals(31, half.typed);
        assertTrue(half.typing());
        assertEquals("x".repeat(31), half.typedScript());
        assertEquals(shown[scripted] + 1000L, half.typeEndAt);
        assertNull(half.check);
        BuildView after = BuildView.at(events, shown, shown[events.size() - 1]);
        assertEquals(bad, after.check);
        assertEquals(after.checkAt, after.firstCheckAt);
        assertTrue(after.active(BuildRun.Step.CHECK));
    }

    @Test
    void theViewCountsWhatWasWrongWithEachTry() {
        BuildRun run = this.run();
        through(run, BuildRun.Step.WRITE);
        run.script("one", 1);
        run.done(BuildRun.Step.WRITE, "");
        run.start(BuildRun.Step.CHECK, "");
        ModuleEngine.Problem p = new ModuleEngine.Problem(1, "no");
        run.checked(new ModuleEngine.Check(List.of(p, p), null, null), 1);
        run.script("two", 2);
        run.checked(new ModuleEngine.Check(List.of(p), null, null), 2);
        run.script("three", 3);
        run.checked(new ModuleEngine.Check(List.of(p), null, null), 3);
        run.fail(BuildRun.Step.CHECK, BuildRun.Status.FAILED, "", BuildRun.Outcome.CHECK_FAILED, null);
        List<BuildRun.Timed> events = run.events();
        BuildView end = BuildView.at(events, StepPacer.schedule(events), Long.MAX_VALUE - 1);
        assertEquals(List.of(2, 1, 1), end.tries);
        assertTrue(end.failed());
    }
}
