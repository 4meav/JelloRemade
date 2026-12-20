package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleWriter;
import com.mentalfrostbyte.jello.ai.tell.build.ScriptModuleEngine;
import com.mentalfrostbyte.jello.script.OfflineScripts;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLHandshakeException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "What was sent" is true: what a build keeps is, turn by turn, the text in the bodies that went over the (fake) network,
 * once for each that did; and what the page only names is the same whoever asks, with nothing from the game in it.
 */
class WhatWasSentTest {
    private static final String KEY = "sk-ant-api03-" + "k".repeat(60);
    private static final String REQUEST = "When my health drops below 6, eat a golden apple.";
    private static final String PLAN = "{\"name\":\"Auto Apple\",\"category\":\"Player\",\"words\":[\"health\"],\"hooks\":[\"Health changes\"],"
            + "\"when\":[\"Health changes\"],\"if\":[\"Health below 6\"],\"do\":[\"Eat a golden apple\"],\"tests\":[{\"given\":\"Health 12\","
            + "\"expect\":\"Does nothing\",\"event\":\"health.changed\",\"values\":{\"player.health\":12},\"acts\":false}]}";
    private static final String SCRIPT = "module \"Auto Apple\" in Player\n\non health.changed {\n  if player.health >= 6: stop\n"
            + "  inventory.eat(\"golden_apple\")\n}";

    private final List<BuildRun.Event.Sent> kept = new ArrayList<>();

    private static String plan(String input) {
        return "{\"model\":\"claude-opus-5-5\",\"stop_reason\":\"tool_use\",\"content\":[{\"type\":\"tool_use\",\"id\":\"t\",\"name\":"
                + "\"plan_module\",\"input\":" + input + "}],\"usage\":{\"input_tokens\":10,\"output_tokens\":10}}";
    }

    private static String script(String script) {
        JsonObject delta = new JsonObject();
        delta.addProperty("type", "text_delta");
        delta.addProperty("text", "```jello\n" + script + "\n```");
        return "data: {\"type\":\"message_start\",\"message\":{\"model\":\"claude-opus-5-5\",\"usage\":{\"input_tokens\":10}}}\n\n"
                + "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":" + delta + "}\n\n"
                + "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":10}}\n\n"
                + "data: {\"type\":\"message_stop\"}\n";
    }

    /** Builds {@code request} with the game's script engine and Anthropic's client over {@code transport}. */
    private BuildRun build(FakeTransport transport, String request, String category) {
        AnthropicModel model = new AnthropicModel(transport, () -> true, ms -> { });
        long[] now = {0};
        BuildRun run = new BuildRun(() -> now[0] += 10);
        new ModuleWriter(call -> {
            ModelReply reply = model.call(KEY, "claude-opus-5-5", call);
            return new TellJello.Called(reply, new TellModels.Cost(0.002, true), TellProvider.ANTHROPIC, reply.model());
        }, new ScriptModuleEngine(OfflineScripts.get(), new ScriptModuleEngine.OnClient() {
            @Override
            public <T> T call(Supplier<T> call) {
                return call.get();
            }
        }), Runnable::run).build(run, request, null, category);
        this.kept.clear();
        run.events().stream().map(BuildRun.Timed::event).forEach(e -> {
            if (e instanceof BuildRun.Event.Sent s) {
                this.kept.add(s);
            }
        });
        return run;
    }

    private static List<ModelCall.Turn> turns(FakeTransport.Sent sent) {
        List<ModelCall.Turn> out = new ArrayList<>();
        JsonArray messages = JsonParser.parseString(sent.body()).getAsJsonObject().getAsJsonArray("messages");
        for (JsonElement e : messages) {
            JsonObject message = e.getAsJsonObject();
            out.add(new ModelCall.Turn("user".equals(message.get("role").getAsString()), message.get("content").getAsString()));
        }
        return out;
    }

    @Test
    void everyRequestIsKeptExactlyAsItWentOutWithItsFixes() {
        // A name the language doesn't have, then a guard that is wrong the other way round: one fix of each kind.
        FakeTransport transport = new FakeTransport().reply(200, plan(PLAN))
                .reply(200, script(SCRIPT.replace("\"golden_apple\"", "golden_apple")))
                .reply(200, script(SCRIPT.replace(">= 6", "< 6")))
                .reply(200, script(SCRIPT));
        this.build(transport, REQUEST, "Item");

        assertEquals(4, transport.sent.size());
        assertEquals(List.of(BuildRun.Ask.PLAN, BuildRun.Ask.SCRIPT, BuildRun.Ask.FIX, BuildRun.Ask.FIX),
                this.kept.stream().map(BuildRun.Event.Sent::ask).toList());
        for (int i = 0; i < 4; i++) {
            assertEquals(turns(transport.sent.get(i)), this.kept.get(i).turns(), "request " + (i + 1));
            assertEquals("Anthropic", this.kept.get(i).service());
            assertEquals("Opus 5.5", this.kept.get(i).model());
        }
        assertTrue(this.kept.get(0).turns().get(0).text().endsWith("\nIts category is Item."));
        List<ModelCall.Turn> last = this.kept.get(3).turns();
        assertEquals(List.of(true, false, true, false, true), last.stream().map(ModelCall.Turn::user).toList());
        assertTrue(last.get(2).text().startsWith("The check found these problems:\nLine 5: "), last.get(2).text());
        assertTrue(last.get(4).text().startsWith("These tests failed:\n"), last.get(4).text());
    }

    @Test
    void whatGoesWithEachRequestIsTheSameForEveryPlayer() {
        FakeTransport one = new FakeTransport().reply(200, plan(PLAN)).reply(200, script(SCRIPT));
        this.build(one, REQUEST, null);
        FakeTransport other = new FakeTransport().reply(200, plan(PLAN)).reply(200, script(SCRIPT));
        this.build(other, "Eat when I'm hurt", "Combat");
        for (int i = 0; i < 2; i++) {
            JsonObject a = JsonParser.parseString(one.sent.get(i).body()).getAsJsonObject();
            JsonObject b = JsonParser.parseString(other.sent.get(i).body()).getAsJsonObject();
            a.remove("messages");
            b.remove("messages");
            assertEquals(a, b, "request " + (i + 1));
            // All text but the turns is the instructions and the hooks; the rest is the model's settings.
            assertTrue(List.of("model", "max_tokens", "output_config", "system", "tools", "tool_choice", "fallbacks", "stream")
                    .containsAll(a.keySet()), a.keySet().toString());
        }
    }

    @Test
    void theKeyIsOnlyEverInTheHeader() {
        FakeTransport transport = new FakeTransport().reply(200, plan(PLAN)).reply(200, script(SCRIPT));
        this.build(transport, REQUEST, null);
        for (FakeTransport.Sent sent : transport.sent) {
            assertEquals(KEY, sent.headers().get("x-api-key"));
            assertFalse(sent.body().contains("sk-ant"));
        }
        assertFalse(this.kept.toString().contains("sk-ant"));
    }

    @Test
    void aRequestSentAgainToABusyServiceCountsTwice() {
        FakeTransport transport = new FakeTransport().reply(200, plan(PLAN)).reply(529, "{}").reply(200, script(SCRIPT));
        this.build(transport, REQUEST, null);
        assertEquals(3, this.kept.size());
        assertEquals(this.kept.get(1), this.kept.get(2));
    }

    @Test
    void onlyWhatLeftIsKept() {
        this.build(new FakeTransport().fail(new ConnectException()), REQUEST, null);
        assertTrue(this.kept.isEmpty(), "no connection");
        this.build(new FakeTransport().fail(new HttpConnectTimeoutException("x")), REQUEST, null);
        assertTrue(this.kept.isEmpty(), "no connection in time");
        this.build(new FakeTransport().fail(new SSLHandshakeException("x")), REQUEST, null);
        assertTrue(this.kept.isEmpty(), "no safe connection");
        this.build(new FakeTransport().fail(new HttpTimeoutException("x")), REQUEST, null);
        assertEquals(1, this.kept.size(), "sent, never answered");
        this.build(new FakeTransport().fail(new IOException("connection reset")), REQUEST, null);
        assertEquals(1, this.kept.size(), "cut off on the way: some of it may have gone out");
        this.build(new FakeTransport().reply(401, "{}"), REQUEST, null);
        assertEquals(1, this.kept.size(), "the service read it and turned it down");
    }

    @Test
    void aCallWithoutAKeyOrAnAddressNeverLeaves() {
        List<String> out = new ArrayList<>();
        ModelCall call = new ModelCall("sys", List.of(), List.of(ModelCall.Turn.user("a")), 10, null)
                .onSent((service, model) -> out.add(service + " " + model));
        FakeTransport transport = new FakeTransport();
        assertThrows(TellFailure.class, () -> new AnthropicModel(transport, () -> true, ms -> { }).call(null, "claude-opus-5-5", call));
        assertThrows(TellFailure.class, () -> new OpenAiModel(transport, () -> null, ms -> { }).call(KEY, "m", call));
        assertTrue(out.isEmpty());
        assertTrue(transport.sent.isEmpty());
    }

    @Test
    void openAiAndOllamaSayWhoGotItAndSendTheSameText() throws Exception {
        String answer = "{\"model\":\"m\",\"choices\":[{\"message\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}";
        List<String> out = new ArrayList<>();
        ModelCall call = new ModelCall("sys", List.of(), List.of(ModelCall.Turn.user("a  b\n  c"), ModelCall.Turn.model("d"),
                ModelCall.Turn.user("e")), 10, null).onSent((service, model) -> out.add(service + " · " + model));
        FakeTransport transport = new FakeTransport().reply(200, answer).reply(503, "{}").reply(200, answer);
        new OpenAiModel(transport, () -> "https://openrouter.ai/api/v1", ms -> { }).call("k", "meta/llama", call);
        new OllamaModel(transport, () -> "http://localhost:11434", ms -> { }).call(null, "llama3.1:8b", call);
        assertEquals(List.of("openrouter.ai · meta/llama", "Ollama · llama3.1:8b", "Ollama · llama3.1:8b"), out);
        for (FakeTransport.Sent sent : transport.sent) {
            assertEquals(call.turns(), turns(sent).subList(1, 4), "after the instructions");
        }
    }
}
