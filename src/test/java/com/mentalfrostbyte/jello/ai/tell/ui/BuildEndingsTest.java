package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngine;
import com.mentalfrostbyte.jello.ai.tell.build.StepPacer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which script lines a failed check shows, and whether its tests or its check failed. */
class BuildEndingsTest {
    @Test
    void aShortScriptIsShownWhole() {
        assertArrayEquals(new int[]{0, 9}, BuildEndings.window(9, 8, 9));
        assertArrayEquals(new int[]{0, 3}, BuildEndings.window(3, 0, 9));
    }

    @Test
    void aLongScriptIsShownAroundTheProblemsLine() {
        assertArrayEquals(new int[]{0, 9}, BuildEndings.window(40, 0, 9), "a problem about the whole script: its start");
        assertArrayEquals(new int[]{0, 9}, BuildEndings.window(40, 2, 9));
        assertArrayEquals(new int[]{13, 22}, BuildEndings.window(40, 20, 9));
        assertArrayEquals(new int[]{31, 40}, BuildEndings.window(40, 40, 9));
        for (int line = 1; line <= 40; line++) {
            int[] w = BuildEndings.window(40, line, 7);
            assertTrue(w[0] < line && line <= w[1], "line " + line);
            assertTrue(w[0] >= 0 && w[1] <= 40 && w[1] - w[0] == 7);
        }
    }

    @Test
    void theLastTrySaysWhetherTheCheckOrATestFailed() {
        ModuleEngine.Summary summary = new ModuleEngine.Summary("Auto Apple", "Player", List.of(), List.of(), 9, List.of());
        ModuleEngine.Check bad = new ModuleEngine.Check(List.of(new ModuleEngine.Problem(8, "no")), null, null);
        ModuleEngine.Check good = new ModuleEngine.Check(List.of(), null, summary);
        ModuleEngine.TestRun failed = new ModuleEngine.TestRun(List.of(
                new ModuleEngine.Outcome(new ModuleEngine.Scenario("a", "a", "acts"), false, "Did nothing")));
        assertFalse(BuildEndings.testsFailed(view(bad, null, null)));
        assertTrue(BuildEndings.testsFailed(view(good, failed, null)));
        assertFalse(BuildEndings.testsFailed(view(good, failed, bad)), "the fix didn't check: its problems count");
    }

    /** The end of a run that checked {@code first}, tested it, and checked {@code second}. */
    private static BuildView view(ModuleEngine.Check first, ModuleEngine.TestRun tested, ModuleEngine.Check second) {
        long[] now = {0};
        BuildRun run = new BuildRun(() -> now[0] += 10);
        run.start(BuildRun.Step.UNDERSTAND, "");
        run.checked(first, 1);
        if (tested != null) {
            run.tested(tested);
        }
        if (second != null) {
            run.checked(second, 2);
        }
        return BuildView.at(run.events(), StepPacer.schedule(run.events()), Long.MAX_VALUE - 1);
    }
}
