package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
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
    private final MemoryVault secrets = new MemoryVault();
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
    void aPageShowsNoSavedKeyWhateverItsShape() {
        this.turnOn();
        assertTrue(this.tell().setKey(TellProvider.OPENAI, "plain0123456789"));
        var hide = this.tell().keyHider();
        assertEquals("a … b sk-ant-… c …", hide.apply("a plain0123456789 b sk-ant-" + "z".repeat(50) + " c " + KEY));
        assertEquals("Plan this module.\n  as  it is", hide.apply("Plan this module.\n  as  it is"));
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
        assertEquals("Not in a world", failure.title());
        assertEquals("Nothing was sent.", failure.detail());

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
        JsonObject body = JsonParser.parseString(this.transport.sent.get(0).body()).getAsJsonObject();
        assertEquals("claude-haiku-5-5", body.get("model").getAsString(), "Haiku 5.5 by default");
        assertEquals("claude-opus-5-5", plan.model(), "the model that answered");
        assertEquals("Opus 5.5", plan.modelName());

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
        assertEquals(expected, first.cost().dollars(), 1e-12);
        assertTrue(first.cost().known());
        TellPlan second = this.send("follow steve");
        assertEquals(2, this.tell().sessionRequests());
        assertEquals(0, this.tell().sessionUnpriced());
        assertEquals(first.cost().dollars() + second.cost().dollars(), this.tell().sessionCost(), 1e-12);
    }

    @Test
    void waitForTheRunningJobQueuesEverything() {
        this.turnOn();
        this.transport.ok("after-current-explore");
        TellPlan plan = this.send("after this explore north 500 blocks then stash at home");
        assertEquals(TellParser.StartMode.AFTER_CURRENT_JOB, plan.mode());
        assertEquals("claude-sonnet-5-5", plan.model(), "priced at the model that answered");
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
        assertEquals(KEY, this.secrets.read(TellKey.TARGET), "the key is in the vault");
        assertEquals("memory", this.tell().keyStoreName());

        this.settings.setAnthropicModel(TellModels.SONNET);
        this.settings.setInventory(false);
        String saved = Files.readString(file);
        assertFalse(saved.contains("sk-ant"), "the key is never in the settings file");
        assertFalse(saved.contains("TESTKEY"));
        JsonObject json = JsonParser.parseString(saved).getAsJsonObject();
        assertEquals("claude-sonnet-5-5", json.get("model").getAsString());
        assertTrue(json.get("enabled").getAsBoolean());
        TellSettings again = TellSettings.load(file);
        assertSame(TellModels.SONNET, again.anthropicModel());
        assertFalse(again.inventory());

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
    void inventoryIsSentUnlessSwitchedOff() {
        assertTrue(new TellSettings(null).inventory(), "on by default");
        this.turnOn();
        this.transport.ok("follow-steve").ok("follow-steve");
        this.send("follow steve");
        assertTrue(this.sentMessage(0).contains("\"inventory\":\"pickaxe: iron"));
        this.settings.setInventory(false);
        this.send("follow steve");
        assertFalse(this.sentMessage(1).contains("pickaxe"));
    }

    // ---- Spending cap (PLAN.md 15.4) -------------------------------------------------------------------------------

    /** An Opus answer billed for 250,000 input tokens: $1.00 at list prices. */
    private static String dollarAnswer() {
        return FakeTransport.fixture("follow-steve")
                .replace("\"input_tokens\": 170", "\"input_tokens\": 250000")
                .replace("\"cache_creation_input_tokens\": 2349", "\"cache_creation_input_tokens\": 0")
                .replace("\"output_tokens\": 96", "\"output_tokens\": 0");
    }

    @Test
    void capIsOneDollarPerSessionByDefault() {
        assertEquals(1.00, this.settings.spendCap());
        this.turnOn();
        this.transport.reply(200, dollarAnswer());
        TellPlan plan = this.send("follow steve");
        assertEquals(1.00, plan.cost().dollars(), 1e-9);
        assertTrue(this.tell().capReached());
        assertEquals(TellJello.State.CAP_REACHED, this.tell().state());
        TellFailure failure = this.tell().send("follow steve", a -> {
            throw new AssertionError("nothing is sent past the cap");
        });
        assertEquals(TellFailure.Kind.CAP_REACHED, failure.kind());
        assertEquals("You've reached this session's $1.00 spending cap", failure.title());
        assertEquals(TellLines.Action.RAISE_CAP, TellLines.failure(failure).action());
        assertEquals(TellLines.Action.RAISE_CAP, TellLines.state(this.tell()).action());
        assertEquals(1, this.transport.sent.size());

        // Raise cap.
        this.settings.setSpendCap(2.00);
        assertEquals(TellJello.State.READY, this.tell().state());
        this.transport.ok("follow-steve");
        this.send("follow steve");

        // No cap.
        this.settings.setSpendCap(null);
        this.transport.reply(200, dollarAnswer()).ok("follow-steve");
        this.send("follow steve");
        assertTrue(this.tell().sessionCost() > 2.00);
        assertFalse(this.tell().capReached());
        this.send("follow steve");
        assertEquals("No cap", TellJello.capText(null));
    }

    @Test
    void capChoicesAreSavedAndKeptInRange(@TempDir Path dir) {
        Path file = dir.resolve("tell.json");
        TellSettings saved = new TellSettings(file);
        saved.setSpendCap(null);
        assertNull(TellSettings.load(file).spendCap(), "No cap survives a restart");
        saved.setSpendCap(0.001);
        assertEquals(0.05, TellSettings.load(file).spendCap(), 1e-9);
        saved.setSpendCap(5000.0);
        assertEquals(100.00, TellSettings.load(file).spendCap(), 1e-9);
        assertEquals(1.00, TellSettings.load(dir.resolve("missing.json")).spendCap(), 1e-9);
    }

    // ---- Other providers (PLAN.md 15.1) ----------------------------------------------------------------------------

    private TellJello threeProviders() {
        this.tell = new TellJello(this.settings, this.secrets, java.util.Map.of(
                TellProvider.ANTHROPIC, new AnthropicModel(this.transport, this.settings::refusalFallback, millis -> {
                }),
                TellProvider.OPENAI, new OpenAiModel(this.transport, this.settings::openaiBase, millis -> {
                }),
                TellProvider.OLLAMA, new OllamaModel(this.transport, this.settings::ollamaBase, millis -> {
                })),
                this.world, () -> this.ai, Runnable::run, Runnable::run);
        return this.tell;
    }

    @Test
    void ollamaNeedsNoKeyCostsNothingAndHasNoCap() {
        TellJello tell = this.threeProviders();
        this.settings.setEnabled(true);
        this.settings.setProvider(TellProvider.OLLAMA);
        assertEquals(TellJello.State.NOT_SET_UP, tell.state(), "no model picked yet");
        assertEquals(TellFailure.Kind.NOT_SET_UP, tell.send("follow steve", a -> {
        }).kind());

        this.transport.ok("ollama-tags");
        TellJello.ModelList[] list = new TellJello.ModelList[1];
        assertTrue(tell.refreshOllamaModels(l -> list[0] = l));
        assertNull(list[0].failure());
        assertEquals(List.of("llama3.1:8b", "qwen3:8b"), tell.ollamaModels());
        assertEquals("llama3.1:8b", this.settings.ollamaModel(), "the first installed model is picked");
        assertEquals(TellJello.State.READY, tell.state());

        this.settings.setSpendCap(0.05);
        this.transport.ok("ollama-follow-steve").ok("ollama-follow-steve");
        TellPlan plan = this.send("follow steve");
        assertEquals(TellModels.Cost.FREE, plan.cost());
        assertEquals("llama3.1:8b", plan.modelName());
        assertTrue(plan.cards().get(0).ready());
        assertEquals(0, tell.sessionCost());
        this.send("follow steve");
        assertFalse(tell.capReached());
        assertTrue(this.transport.sent.stream().noneMatch(sent -> sent.uri().getPath().contains("pull")), "never pulls");
    }

    @Test
    void theBuiltInReaderSendsNothingAndCostsNothing() {
        TellJello tell = this.threeProviders();
        this.settings.setEnabled(true);
        this.settings.setProvider(TellProvider.BUILT_IN);
        assertEquals(TellJello.State.READY, tell.state(), "no key and no model to pick");

        TellPlan plan = this.send("mine 20 iron then go home");
        assertEquals(2, plan.cards().size());
        assertTrue(plan.cards().get(0).ready());
        assertEquals(TellModels.Cost.FREE, plan.cost());
        assertEquals("Built-in reader · free · nothing was sent", TellLines.costLine(plan));
        assertFalse(this.send("make it nice").understood());
        assertEquals(0, this.transport.sent.size());
        assertEquals(0, tell.sessionCost());
        assertFalse(tell.capReached());
        assertEquals(TellFailure.Kind.NOT_SET_UP, tell.callBlocked().kind(), "goals and Build a module need a model");
        assertNull(TellKey.target(TellProvider.BUILT_IN));
        assertFalse(TellProvider.BUILT_IN.needsKey());
    }

    @Test
    void ollamaWithNoModelsSaysHowToGetOne() {
        TellJello tell = this.threeProviders();
        this.settings.setProvider(TellProvider.OLLAMA);
        this.transport.reply(200, "{\"models\":[]}");
        TellJello.ModelList[] list = new TellJello.ModelList[1];
        assertTrue(tell.refreshOllamaModels(l -> list[0] = l));
        assertEquals(TellFailure.Kind.NOT_SET_UP, list[0].failure().kind());
        assertTrue(list[0].failure().getMessage().contains("ollama pull"));
        assertEquals("", this.settings.ollamaModel());
    }

    @Test
    void openAiCompatibleWithoutPricesCountsZero() {
        TellJello tell = this.threeProviders();
        this.settings.setEnabled(true);
        this.settings.setProvider(TellProvider.OPENAI);
        this.settings.setOpenaiModel("gpt-fixture-mini");
        assertEquals(TellJello.State.READY, tell.state(), "a key is optional");
        assertTrue(tell.setKey(OpenAiModelTest.KEY));
        assertFalse(this.tell().hasKey(TellProvider.ANTHROPIC), "keys are kept per provider");
        assertEquals(OpenAiModelTest.KEY, this.secrets.read(TellKey.TARGET_OPENAI));
        assertNull(this.secrets.read(TellKey.TARGET));
        assertEquals("sk-…NKEY", tell.maskedKey());

        this.transport.ok("openai-mine-go-home").ok("openai-mine-go-home");
        TellPlan unpriced = this.send("mine 20 iron then go home");
        assertFalse(unpriced.cost().known());
        assertEquals(0, tell.sessionCost());
        assertEquals(1, tell.sessionUnpriced());
        assertEquals("Bearer " + OpenAiModelTest.KEY, this.transport.sent.get(0).headers().get("authorization"));
        assertEquals(2, unpriced.cards().size());

        assertTrue(this.settings.setOpenaiPrices(0.50, 2.00));
        TellPlan priced = this.send("mine 20 iron then go home");
        assertTrue(priced.cost().known());
        assertEquals((3000 * 0.50 + 100 * 2.00) / 1_000_000.0, priced.cost().dollars(), 1e-12);
        assertFalse(this.settings.setOpenaiPrices(-1.0, 2.00));
        assertFalse(this.settings.setOpenaiBase("http://example.com/v1"));
        assertEquals("https://api.openai.com/v1", this.settings.openaiBase());
    }

    @Test
    void providerSettingsSurviveARestart(@TempDir Path dir) {
        Path file = dir.resolve("tell.json");
        TellSettings saved = new TellSettings(file);
        saved.setProvider(TellProvider.OLLAMA);
        saved.setOllamaModel("qwen3:8b");
        assertTrue(saved.setOpenaiBase("http://localhost:1234/v1/"));
        saved.setOpenaiModel("local-model");
        saved.setOpenaiPrices(0.25, null);
        TellSettings again = TellSettings.load(file);
        assertEquals(TellProvider.OLLAMA, again.provider());
        assertEquals("qwen3:8b", again.modelId());
        assertEquals("http://localhost:1234/v1", again.openaiBase());
        assertEquals("local-model", again.openaiModel());
        assertEquals(0.25, again.openaiPriceIn());
        assertNull(again.openaiPriceOut());
        assertEquals(OllamaModel.DEFAULT_BASE, again.ollamaBase());
    }

    @Test
    void openWithHandsTheWordsToTheBoxAndDoesNothingBeforeTheClientStarts() {
        TellJello.setOpener(null);
        TellJello.openWith("mine 20 iron"); // no UI yet: nothing happens, nothing throws

        List<String> opened = new ArrayList<>();
        TellJello.setOpener(opened::add);
        try {
            TellJello.openWith("  mine 20 iron then go home \n");
            assertEquals(List.of("mine 20 iron then go home"), opened);
        } finally {
            TellJello.setOpener(null);
        }
    }
}
