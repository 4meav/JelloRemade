package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** OpenAI-compatible services and Ollama (PLAN.md section 15.1), against recorded answers. No network. */
class OpenAiModelTest {
    /** Not a real key. */
    static final String KEY = "sk-test-" + "OPENKEY".repeat(5);

    private final FakeTransport transport = new FakeTransport();
    private final List<Long> sleeps = new ArrayList<>();
    private String base = "https://openrouter.ai/api/v1/";

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private OpenAiModel model() {
        return new OpenAiModel(this.transport, () -> this.base, this.sleeps::add);
    }

    private ModelReply ask(String key) throws Exception {
        return this.model().ask(key, "gpt-fixture-mini", "<game>\n{}\n</game>\n<request>x</request>");
    }

    private TellFailure failure(String key) {
        return assertThrows(TellFailure.class, () -> this.ask(key));
    }

    @Test
    void requestShape() throws Exception {
        this.transport.ok("openai-mine-go-home");
        this.ask(KEY);
        FakeTransport.Sent sent = this.transport.sent.get(0);
        assertEquals("POST", sent.method());
        assertEquals("https://openrouter.ai/api/v1/chat/completions", sent.uri().toString());
        assertEquals("Bearer " + KEY, sent.headers().get("authorization"));
        assertFalse(sent.body().contains(KEY), "the key is only in the header");
        assertEquals(Transport.DEFAULT_TIMEOUT, sent.timeout());

        JsonObject body = JsonParser.parseString(sent.body()).getAsJsonObject();
        assertEquals("gpt-fixture-mini", body.get("model").getAsString());
        assertEquals("auto", body.get("tool_choice").getAsString());
        assertFalse(body.get("stream").getAsBoolean());
        JsonArray messages = body.getAsJsonArray("messages");
        assertEquals("system", messages.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals(TellPrompt.SYSTEM, messages.get(0).getAsJsonObject().get("content").getAsString());
        assertEquals("user", messages.get(1).getAsJsonObject().get("role").getAsString());

        JsonArray tools = body.getAsJsonArray("tools");
        assertEquals(TellPrompt.tools().size(), tools.size(), "the same tools as Anthropic");
        for (int i = 0; i < tools.size(); i++) {
            JsonObject tool = tools.get(i).getAsJsonObject();
            assertEquals("function", tool.get("type").getAsString());
            JsonObject function = tool.getAsJsonObject("function");
            JsonObject anthropic = TellPrompt.tools().get(i).getAsJsonObject();
            assertEquals(anthropic.get("name"), function.get("name"));
            assertEquals(anthropic.get("input_schema"), function.get("parameters"), "the same schema");
            assertFalse(function.has("strict"));
        }
    }

    @Test
    void noKeyNoAuthorization() throws Exception {
        this.base = "http://127.0.0.1:1234/v1";
        this.transport.ok("openai-mine-go-home");
        this.ask(null);
        FakeTransport.Sent sent = this.transport.sent.get(0);
        assertEquals("http://127.0.0.1:1234/v1/chat/completions", sent.uri().toString());
        assertNull(sent.headers().get("authorization"));
    }

    @Test
    void readsToolCallsUsageAndModel() throws Exception {
        this.transport.ok("openai-mine-go-home");
        ModelReply reply = this.ask(KEY);
        assertEquals(2, reply.calls().size());
        assertEquals("mine", reply.calls().get(0).name());
        assertEquals(20, reply.calls().get(0).input().get("count").getAsInt());
        assertEquals("home", reply.calls().get(1).input().get("place").getAsString());
        assertEquals("gpt-fixture-mini", reply.model());
        assertEquals(new ModelReply.Usage(2000, 100, 1000, 0), reply.usage());
    }

    @Test
    void argumentsAsAnObjectOrUnreadable() throws Exception {
        this.transport.reply(200, chat("{\"name\":\"follow\",\"arguments\":{\"target\":\"steve\",\"kind\":\"player\"}}", "tool_calls"))
                .reply(200, chat("{\"name\":\"follow\",\"arguments\":\"{not json\"}", "tool_calls"));
        assertEquals("steve", this.ask(KEY).calls().get(0).input().get("target").getAsString());
        ModelReply bad = this.ask(KEY);
        assertNull(bad.calls().get(0).input(), "kept, so the card says Jello couldn't read it");
        TellParser.Draft draft = new TellParser(new FakeTellWorld(), new FakeJelloAi()).draft(bad.calls().get(0));
        assertEquals("Jello couldn't read this job", draft.refusal());
    }

    @Test
    void cutOffRefusalAndUnreadable() {
        this.transport.reply(200, chat(null, "length"))
                .reply(200, chat(null, "content_filter"))
                .reply(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"refusal\":\"no\"},\"finish_reason\":\"stop\"}]}")
                .reply(200, "{\"choices\":[]}")
                .reply(200, "not json");
        assertEquals(TellFailure.Kind.CUT_OFF, this.failure(KEY).kind());
        assertEquals(TellFailure.Kind.REFUSAL, this.failure(KEY).kind());
        assertEquals(TellFailure.Kind.REFUSAL, this.failure(KEY).kind());
        assertEquals(TellFailure.Kind.UNREADABLE, this.failure(KEY).kind());
        assertEquals(TellFailure.Kind.UNREADABLE, this.failure(KEY).kind());
    }

    @Test
    void statusesNameTheService() {
        this.transport.reply(401, "{\"error\":{\"message\":\"Incorrect API key provided: " + KEY + "\"}}")
                .reply(402, "{}")
                .reply(404, "{\"error\":{\"message\":\"model not found\"}}")
                .reply(400, "{\"error\":{\"message\":\"bad thing with key " + KEY + "\"}}");
        TellFailure badKey = this.failure(KEY);
        assertEquals(TellFailure.Kind.BAD_KEY, badKey.kind());
        assertTrue(badKey.getMessage().startsWith("openrouter.ai didn't accept your key"), badKey.getMessage());
        assertEquals(TellFailure.Kind.BILLING, this.failure(KEY).kind());
        TellFailure missing = this.failure(KEY);
        assertEquals(TellFailure.Kind.NOT_ALLOWED, missing.kind());
        assertTrue(missing.getMessage().contains("gpt-fixture-mini"));
        TellFailure bad = this.failure(KEY);
        assertEquals(TellFailure.Kind.BAD_REQUEST, bad.kind());
        assertFalse(bad.getMessage().contains("OPENKEY"), "the key is never shown");
    }

    @Test
    void retriesOnceLikeAnthropic() throws Exception {
        this.transport.reply(429, "{}", Map.of("retry-after", "2")).ok("openai-mine-go-home")
                .reply(503, "{}").ok("openai-mine-go-home")
                .reply(503, "{}").reply(503, "{}");
        this.ask(KEY);
        this.ask(KEY);
        assertEquals(TellFailure.Kind.BUSY, this.failure(KEY).kind(), "only one retry");
        assertEquals(List.of(2000L, AnthropicModel.BUSY_RETRY_MS, AnthropicModel.BUSY_RETRY_MS), this.sleeps);
        assertEquals(6, this.transport.sent.size());
    }

    @Test
    void offlineAndTimeout() {
        this.transport.fail(new ConnectException("refused")).fail(new HttpTimeoutException("slow"));
        TellFailure offline = this.failure(KEY);
        assertEquals(TellFailure.Kind.OFFLINE, offline.kind());
        assertTrue(offline.getMessage().contains("openrouter.ai"));
        assertEquals(TellFailure.Kind.TIMEOUT, this.failure(KEY).kind());
    }

    @Test
    void addressAndModelMustBeSet() {
        this.base = "http://example.com/v1";
        assertEquals(TellFailure.Kind.NOT_SET_UP, this.failure(KEY).kind(), "plain HTTP off this computer");
        this.base = "https://api.openai.com/v1";
        TellFailure noModel = assertThrows(TellFailure.class, () -> this.model().ask(KEY, " ", "x"));
        assertEquals(TellFailure.Kind.NOT_SET_UP, noModel.kind());
        assertTrue(this.transport.sent.isEmpty());
    }

    @Test
    void checkKeyListsModels() throws Exception {
        this.transport.reply(200, "{\"data\":[]}").reply(401, "{}");
        assertTrue(this.model().checkKey(KEY));
        assertEquals("GET", this.transport.sent.get(0).method());
        assertEquals("https://openrouter.ai/api/v1/models", this.transport.sent.get(0).uri().toString());
        assertFalse(this.model().checkKey("sk-wrong-key-123"));
    }

    // ---- Ollama ---------------------------------------------------------------------------------------------------

    @Test
    void ollamaUsesItsOpenAiEndpointWithNoKey() throws Exception {
        this.transport.ok("ollama-follow-steve");
        OllamaModel ollama = new OllamaModel(this.transport, () -> OllamaModel.DEFAULT_BASE, this.sleeps::add);
        ModelReply reply = ollama.ask("ignored", "llama3.1:8b", "x");
        FakeTransport.Sent sent = this.transport.sent.get(0);
        assertEquals("http://127.0.0.1:11434/v1/chat/completions", sent.uri().toString());
        assertNull(sent.headers().get("authorization"), "Ollama takes no key");
        assertEquals(OllamaModel.TIMEOUT, sent.timeout());
        assertEquals("follow", reply.calls().get(0).name());
        assertEquals("llama3.1:8b", reply.model());
    }

    @Test
    void ollamaListsInstalledModelsAndNeverPulls() throws Exception {
        this.transport.ok("ollama-tags").reply(200, "{\"models\":[]}");
        OllamaModel ollama = new OllamaModel(this.transport, () -> OllamaModel.DEFAULT_BASE);
        assertEquals(List.of("llama3.1:8b", "qwen3:8b"), ollama.installedModels());
        assertEquals(List.of(), ollama.installedModels());
        for (FakeTransport.Sent sent : this.transport.sent) {
            assertEquals("GET", sent.method());
            assertEquals("/api/tags", sent.uri().getPath());
        }
    }

    @Test
    void ollamaNotRunning() {
        this.transport.fail(new ConnectException("refused")).fail(new ConnectException("refused"));
        OllamaModel ollama = new OllamaModel(this.transport, () -> OllamaModel.DEFAULT_BASE);
        TellFailure tags = assertThrows(TellFailure.class, ollama::installedModels);
        assertEquals(TellFailure.Kind.OFFLINE, tags.kind());
        assertEquals("Ollama isn't running at 127.0.0.1:11434. Start Ollama, then try again.", tags.getMessage());
        TellFailure ask = assertThrows(TellFailure.class, () -> ollama.ask(null, "llama3.1:8b", "x"));
        assertEquals(tags.getMessage(), ask.getMessage());
    }

    private static String chat(String function, String finish) {
        String calls = function == null ? "" : ",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":" + function + "}]";
        return "{\"model\":\"gpt-fixture-mini\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":null"
                + calls + "},\"finish_reason\":\"" + finish + "\"}]}";
    }
}
