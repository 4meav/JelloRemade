package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Typed text → recorded answer → cards → clicks → the fake engine's jobs and queue. No network. */
class TellJelloTest {
    private static final String KEY = AnthropicModelTest.KEY;

    private final FakeTransport transport = new FakeTransport();
    private final FakeTellWorld world = new FakeTellWorld();
    private final FakeJelloAi ai = new FakeJelloAi();
    private final MemorySecretStore secrets = new MemorySecretStore();
    private final List<Runnable> workerQueue = new ArrayList<>();
    private boolean holdWorker;
    private TellSettings settings = new TellSettings(null);
    private TellJello tell;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private TellJello tell() {
        if (this.tell == null) {
            this.tell = new TellJello(this.settings, this.secrets,
                    new AnthropicModel(this.transport, this.settings::refusalFallback, millis -> {
                    }),
                    this.world, () -> this.ai,
                    task -> {
                        if (this.holdWorker) {
                            this.workerQueue.add(task);
                        } else {
                            task.run();
                        }
                    },
                    Runnable::run);
        }
        return this.tell;
    }

    private void turnOn() {
        this.settings.setEnabled(true);
        assertTrue(this.tell().setKey(KEY + "\n"));
    }

    /** The user message of request {@code index}, as the model reads it. */
    private String sentMessage(int index) {
        JsonObject body = JsonParser.parseString(this.transport.sent.get(index).body()).getAsJsonObject();
        return body.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
    }

    private TellPlan send(String typed) {
        TellJello.Answer[] answer = new TellJello.Answer[1];
        assertNull(this.tell().send(typed, a -> answer[0] = a));
        assertNotNull(answer[0], "the answer came back");
        assertNull(answer[0].failure(), () -> "failed: " + answer[0].failure().getMessage());
        return answer[0].plan();
    }

    @Test
    void offByDefaultAndNothingIsSent() {
        assertFalse(this.settings.enabled());
        assertEquals(TellJello.State.OFF, this.tell().state());
        TellFailure failure = this.tell().send("go home", a -> {
            throw new AssertionError("no answer expected");
        });
        assertNotNull(failure);
        assertEquals(TellFailure.Kind.OFF, failure.kind());
        assertTrue(this.transport.sent.isEmpty());
    }

    @Test
    void noKeyNotAvailableAndEmptySendNothing() {
        this.settings.setEnabled(true);
        assertEquals(TellJello.State.NO_KEY, this.tell().state());
        assertEquals(TellFailure.Kind.NO_KEY, this.tell().send("go home", a -> {
        }).kind());

        assertTrue(this.tell().setKey(KEY));
        this.ai.available = false;
        assertEquals(TellJello.State.NOT_AVAILABLE, this.tell().state());
        assertEquals("Not in a world", this.tell().unavailableReason());
        TellFailure failure = this.tell().send("go home", a -> {
        });
        assertEquals(TellFailure.Kind.NOT_AVAILABLE, failure.kind());
        assertEquals("Not in a world", failure.getMessage());

        this.ai.available = true;
        assertEquals(TellFailure.Kind.EMPTY, this.tell().send("  \n ", a -> {
        }).kind());
        assertTrue(this.transport.sent.isEmpty());
    }

    @Test
    void mineThenGoHomeRunsAsOneStartAndOneQueuedJob() {
        this.turnOn();
        this.transport.ok("mine-iron-go-home");
        TellPlan plan = this.send("mine 20 iron then go home");

        assertTrue(this.sentMessage(0).endsWith("<request>mine 20 iron then go home</request>"));
        assertEquals(KEY, this.transport.sent.get(0).headers().get("x-api-key"));
        assertEquals("mine 20 iron then go home", plan.text());
        assertTrue(plan.understood());
        assertEquals(2, plan.cards().size());
        assertTrue(plan.cards().get(0).ready());
        assertTrue(plan.cards().get(1).ready());
        assertEquals(TellParser.StartMode.NOW, plan.mode());
        JobSpec.Mine mine = assertInstanceOf(JobSpec.Mine.class, plan.cards().get(0).spec());
        assertEquals(MineRules.WhenDone.NEXT_IN_QUEUE, mine.rules().whenDone());
        assertSame(TellModels.OPUS, plan.model());

        // Nothing starts without a click.
        assertTrue(this.ai.started.isEmpty());
        assertTrue(this.ai.queued.isEmpty());

        assertNull(this.tell().runAll(plan));
        assertEquals(List.of(mine), this.ai.started);
        assertEquals(1, this.ai.queued.size());
        JobSpec.GoTo home = assertInstanceOf(JobSpec.GoTo.class, this.ai.queued.get(0));
        assertEquals("Home", home.label());
        assertTrue(plan.done(0));
        assertTrue(plan.done(1));
        assertEquals(StartResult.Outcome.STARTED, plan.result(0).outcome());
        assertEquals(StartResult.Outcome.QUEUED, plan.result(1).outcome());

        // A second click does nothing.
        assertNull(this.tell().run(plan, 0));
        assertEquals(1, this.ai.started.size());
    }

    @Test
    void sessionCountsRequestsAndCost() {
        this.turnOn();
        this.transport.ok("mine-iron-go-home").ok("follow-steve");
        TellPlan first = this.send("mine 20 iron then go home");
        double expected = (182 * 4.00 + 212 * 20.00 + 2349 * 0.20) / 1_000_000.0;
        assertEquals(expected, first.cost(), 1e-12);
        TellPlan second = this.send("follow steve");
        assertEquals(2, this.tell().sessionRequests());
        assertEquals(first.cost() + second.cost(), this.tell().sessionCost(), 1e-12);
    }

    @Test
    void waitForTheRunningJobQueuesEverything() {
        this.turnOn();
        this.transport.ok("after-current-explore");
        TellPlan plan = this.send("after this explore north 500 blocks then stash at home");
        assertEquals(TellParser.StartMode.AFTER_CURRENT_JOB, plan.mode());
        assertSame(TellModels.SONNET, plan.model(), "priced at the model that answered");
        assertNull(this.tell().runAll(plan));
        assertTrue(this.ai.started.isEmpty());
        assertEquals(2, this.ai.queued.size());
    }

    @Test
    void singleCardRunAndQueue() {
        this.turnOn();
        this.transport.ok("mine-iron-go-home");
        TellPlan plan = this.send("mine 20 iron then go home");
        StartResult queued = this.tell().enqueue(plan, 1);
        assertEquals(StartResult.Outcome.QUEUED, queued.outcome());
        assertNull(this.tell().enqueue(plan, 1), "already queued");
        assertEquals(StartResult.Outcome.STARTED, this.tell().run(plan, 0).outcome());
        assertNull(this.tell().runAll(plan), "nothing left");
        assertEquals(1, this.ai.started.size());
        assertEquals(1, this.ai.queued.size());
    }

    @Test
    void runAllStopsAtTheFirstJobJelloAiDoesNotTake() {
        this.turnOn();
        this.transport.ok("mine-iron-go-home");
        TellPlan plan = this.send("mine 20 iron then go home");
        this.ai.answer = spec -> spec instanceof JobSpec.Mine ? StartResult.refused("Needs the Baritone add-on") : null;
        StartResult result = this.tell().runAll(plan);
        assertNotNull(result);
        assertEquals("Needs the Baritone add-on", result.reason());
        assertTrue(this.ai.started.isEmpty());
        assertTrue(this.ai.queued.isEmpty(), "going home without the mining would be wrong");
        assertFalse(plan.done(0));
    }

    @Test
    void refusedCardsAndNotUnderstood() {
        this.turnOn();
        this.transport.ok("go-to-base").ok("cannot-do-chat").ok("text-only");
        TellPlan base = this.send("go to my base");
        assertFalse(base.cards().get(0).ready());
        assertFalse(base.anyReady());
        assertNull(this.tell().runAll(base));
        assertTrue(this.ai.started.isEmpty());

        TellPlan chat = this.send("say hi in chat");
        assertFalse(chat.understood());
        assertEquals("Jello AI walks and mines; it can't send chat messages.", chat.notUnderstood());

        TellPlan unclear = this.send("do the thing");
        assertFalse(unclear.understood());
        assertEquals("I'm not sure what you'd like Jello to do.", unclear.notUnderstood());
    }

    @Test
    void failuresComeBackOnTheClientThread() {
        this.turnOn();
        this.transport.reply(401, "{}");
        TellJello.Answer[] answer = new TellJello.Answer[1];
        assertNull(this.tell().send("go home", a -> answer[0] = a));
        assertNull(answer[0].plan());
        assertEquals(TellFailure.Kind.BAD_KEY, answer[0].failure().kind());
        assertEquals(0, this.tell().sessionRequests());
        assertFalse(this.tell().sending());
    }

    @Test
    void oneRequestAtATime() {
        this.turnOn();
        this.holdWorker = true;
        this.transport.ok("follow-steve");
        List<TellJello.Answer> answers = new ArrayList<>();
        assertNull(this.tell().send("follow steve", answers::add));
        assertEquals(TellJello.State.SENDING, this.tell().state());
        assertEquals(TellFailure.Kind.BUSY_SENDING, this.tell().send("follow steve", answers::add).kind());
        this.workerQueue.remove(0).run();
        assertEquals(1, answers.size());
        assertEquals(TellJello.State.READY, this.tell().state());
    }

    @Test
    void focusPreviewsAndCloseCancels() {
        this.turnOn();
        this.transport.ok("mine-iron-go-home");
        TellPlan plan = this.send("mine 20 iron then go home");
        this.tell().focus(plan, 1);
        assertSame(plan.cards().get(1).spec(), this.ai.previewing);
        this.tell().close(plan);
        assertNull(this.ai.previewing);
        assertEquals(1, this.ai.previewCancels);
    }

    @Test
    void theKeyIsCheckedMaskedRemovedAndNeverSaved(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("ai").resolve("tell.json");
        this.settings = TellSettings.load(file);
        this.settings.setEnabled(true);
        assertFalse(this.tell().setKey("sk-ant-short"), "too short");
        assertFalse(this.tell().setKey("not a key at all, but long enough to pass the length check"));
        assertFalse(this.tell().hasKey());
        assertTrue(this.tell().setKey("  " + KEY + "  "));
        assertTrue(this.tell().hasKey());
        assertEquals("sk-ant-…TKEY", this.tell().maskedKey());
        assertFalse(this.tell().keyPersistent());

        this.settings.setModel(TellModels.HAIKU);
        this.settings.setInventory(true);
        String saved = Files.readString(file);
        assertFalse(saved.contains("sk-ant"), "the key is never in the settings file");
        assertFalse(saved.contains("TESTKEY"));
        JsonObject json = JsonParser.parseString(saved).getAsJsonObject();
        assertEquals("claude-haiku-5-5", json.get("model").getAsString());
        assertTrue(json.get("enabled").getAsBoolean());
        TellSettings again = TellSettings.load(file);
        assertSame(TellModels.HAIKU, again.model());
        assertTrue(again.inventory());

        this.transport.reply(200, "{\"data\":[]}");
        TellJello.KeyCheck[] check = new TellJello.KeyCheck[1];
        assertTrue(this.tell().checkKey(c -> check[0] = c));
        assertTrue(check[0].accepted());

        this.tell().removeKey();
        assertFalse(this.tell().hasKey());
        assertEquals("", this.tell().maskedKey());
        assertFalse(this.tell().checkKey(c -> {
        }));
    }

    @Test
    void inventoryIsSentOnlyWhenSwitchedOn() {
        this.turnOn();
        this.transport.ok("follow-steve").ok("follow-steve");
        this.send("follow steve");
        assertFalse(this.sentMessage(0).contains("pickaxe"));
        this.settings.setInventory(true);
        this.send("follow steve");
        assertTrue(this.sentMessage(1).contains("\"inventory\":\"pickaxe: iron"));
    }
}
