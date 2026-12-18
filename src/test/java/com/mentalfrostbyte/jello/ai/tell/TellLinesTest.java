package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The words of boards t01 to t03 and t05e. */
class TellLinesTest {

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void failureLinesMatchTheBoards() {
        TellLines.Line badKey = TellLines.failure(TellFailure.badKey("Anthropic"));
        assertEquals("Anthropic didn't accept your key", badKey.title());
        assertEquals("Check it in Settings › Tell Jello. Nothing was charged.", badKey.detail());
        assertEquals(TellLines.Tone.DANGER, badKey.tone());
        assertEquals(TellLines.Action.SETTINGS, badKey.action());
        assertEquals("Settings…", badKey.action().label());

        TellLines.Line offline = TellLines.failure(TellFailure.offline("Anthropic"));
        assertEquals("Can't reach Anthropic", offline.title());
        assertEquals(TellLines.Action.TRY_AGAIN, offline.action());

        TellLines.Line wait = TellLines.failure(TellFailure.rateLimit(20));
        assertEquals("Too many requests on your key", wait.title());
        assertEquals("Try again in 20 s.", wait.detail());
        assertEquals(TellLines.Action.NONE, wait.action());

        TellLines.Line billing = TellLines.failure(TellFailure.billing("Anthropic"));
        assertEquals("Your Anthropic account needs credit", billing.title());
        assertEquals("console.anthropic.com › Billing.", billing.detail());

        TellLines.Line cap = TellLines.failure(TellFailure.capReached("$1.00"));
        assertEquals(TellLines.Icon.CLOCK, cap.icon());
        assertEquals("Raise cap…", cap.action().label());

        TellLines.Line noModels = TellLines.failure(TellFailure.noOllamaModels());
        assertEquals("No models installed", noModels.title());
        assertEquals(TellLines.Action.SETTINGS, noModels.action());
    }

    @Test
    void boxStates() {
        TellSettings settings = new TellSettings(null);
        FakeJelloAi ai = new FakeJelloAi();
        TellJello tell = new TellJello(settings, new MemoryVault(), new AnthropicModel(new FakeTransport(), () -> true),
                new FakeTellWorld(), () -> ai, Runnable::run, Runnable::run);
        assertEquals("Tell Jello is off", TellLines.state(tell).title());
        assertEquals("Turn on…", TellLines.state(tell).action().label());
        settings.setEnabled(true);
        assertEquals("Add your Anthropic API key", TellLines.state(tell).title());
        assertEquals(TellLines.Action.SET_UP, TellLines.state(tell).action());
        tell.setKey(AnthropicModelTest.KEY);
        assertNull(TellLines.state(tell), "ready: the placeholder shows");
        assertEquals("Asking Haiku 5.5…", TellLines.asking(tell));
        ai.available = false;
        assertEquals("Not in a world", TellLines.state(tell).title());
    }

    @Test
    void moneyAndCounts() {
        assertEquals("0.02 ¢", TellLines.money(0.0002));
        assertEquals("1.4 ¢", TellLines.money(0.014));
        assertEquals("$0.12", TellLines.money(0.12));
        assertEquals("$2.40", TellLines.money(2.4));
        assertEquals("2,431", TellLines.count(2431));
    }

    @Test
    void headerCostAndChips() {
        TellCard ready = new TellCard("follow", "Follow Steve", new JobSpec.Follow("Steve", false, 3, "Steve"), null, List.of(),
                Permission.Value.ALLOWED, Estimate.UNKNOWN);
        assertEquals(new TellLines.Chip("Ready", TellLines.Tone.OK), TellLines.chip(ready));
        TellCard asks = new TellCard("follow", "Follow Steve", new JobSpec.Follow("Steve", false, 3, "Steve"), null, List.of(),
                Permission.Value.ASK, Estimate.UNKNOWN);
        assertEquals(new TellLines.Chip("Asks first", TellLines.Tone.WARN), TellLines.chip(asks));
        TellCard refused = new TellCard("mine", "Mine diamonds", null, "Mining is off on Cobble SMP", List.of(),
                Permission.Value.OFF, Estimate.UNKNOWN);
        TellCard unknown = new TellCard("go_to", "Go to “base”", null, "No saved place called “base”", List.of(), null, Estimate.UNKNOWN);
        assertEquals(new TellLines.Chip("Not allowed here", TellLines.Tone.DANGER), TellLines.chip(refused));
        assertEquals(new TellLines.Chip("Can't run", TellLines.Tone.DANGER), TellLines.chip(unknown));

        TellPlan plan = new TellPlan("x", List.of(refused, unknown), TellParser.StartMode.NOW, null, 2, TellProvider.ANTHROPIC,
                "claude-haiku-5-5", new ModelReply.Usage(212, 212, 2219, 0), new TellModels.Cost(0.0002, true));
        assertEquals("Jello understood · 2 jobs · 0 can run here · 2 left out (8 at most)", TellLines.header(plan));
        assertEquals("Haiku 5.5 · 2,431 in · 212 out · about 0.02 ¢", TellLines.costLine(plan));

        TellPlan unpriced = new TellPlan("x", List.of(), TellParser.StartMode.NOW, "", 0, TellProvider.OPENAI, "gpt-fixture-mini",
                new ModelReply.Usage(100, 10, 0, 0), TellModels.Cost.UNKNOWN);
        assertEquals("gpt-fixture-mini · 100 in · 10 out · cost unknown", TellLines.costLine(unpriced));
        TellPlan local = new TellPlan("x", List.of(), TellParser.StartMode.NOW, "Saying things in chat isn't a Jello AI job", 0,
                TellProvider.OLLAMA, "llama3.1:8b", new ModelReply.Usage(100, 10, 0, 0), TellModels.Cost.FREE);
        assertEquals("llama3.1:8b · 100 in · 10 out · free", TellLines.costLine(local));
        assertEquals("“Saying things in chat isn't a Jello AI job” Try “mine 20 iron then go home”.",
                TellLines.notUnderstood(local).detail());
        assertEquals("Jello understood · 1 job", TellLines.header(new TellPlan("x", List.of(ready), TellParser.StartMode.NOW, null, 0,
                TellProvider.OLLAMA, "m", ModelReply.Usage.NONE, TellModels.Cost.FREE)));
    }
}
