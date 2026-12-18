package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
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

/** Headers, retries and every failure in PLAN.md section 8, against recorded answers. No network. */
class AnthropicModelTest {
    /** Not a real key: the right prefix and length only. */
    static final String KEY = "sk-ant-test-" + "TESTKEY".repeat(6);

    private final FakeTransport transport = new FakeTransport();
    private final List<Long> sleeps = new ArrayList<>();

    private AnthropicModel model(boolean fallback) {
        return new AnthropicModel(this.transport, () -> fallback, this.sleeps::add);
    }

    private ModelReply ask(boolean fallback, TellModels.Model model) throws Exception {
        return this.model(fallback).ask(KEY, model.id(), "<game>\n{}\n</game>\n<request>x</request>");
    }

    private TellFailure failure(boolean fallback, TellModels.Model model) {
        return assertThrows(TellFailure.class, () -> this.ask(fallback, model));
    }

    @Test
    void headersAndAddress() throws Exception {
        this.transport.ok("mine-iron-go-home");
        this.ask(true, TellModels.OPUS);
        FakeTransport.Sent sent = this.transport.sent.get(0);
        assertEquals("POST", sent.method());
        assertEquals("https", sent.uri().getScheme());
        assertEquals("api.anthropic.com", sent.uri().getHost());
        assertEquals("/v1/messages", sent.uri().getPath());
        assertEquals(KEY, sent.headers().get("x-api-key"));
        assertEquals("2026-10-21", sent.headers().get("anthropic-version"));
        assertEquals("application/json", sent.headers().get("content-type"));
        assertEquals("server-side-fallback-2026-07-01", sent.headers().get("anthropic-beta"));
        assertFalse(sent.body().contains(KEY), "the key is only in the header");
        JsonObject body = JsonParser.parseString(sent.body()).getAsJsonObject();
        assertEquals("default", body.get("fallbacks").getAsString());
    }

    @Test
    void noBetaHeaderWithoutFallbackOrOnHaiku() throws Exception {
        this.transport.ok("text-only").ok("text-only");
        this.ask(false, TellModels.OPUS);
        this.ask(true, TellModels.HAIKU);
        for (FakeTransport.Sent sent : this.transport.sent) {
            assertNull(sent.headers().get("anthropic-beta"));
            assertFalse(JsonParser.parseString(sent.body()).getAsJsonObject().has("fallbacks"));
        }
    }

    @Test
    void readsToolCallsInOrderWithUsage() throws Exception {
        this.transport.ok("mine-iron-go-home");
        ModelReply reply = this.ask(true, TellModels.OPUS);
        assertEquals("tool_use", reply.stopReason());
        assertEquals(2, reply.calls().size());
        assertEquals("mine", reply.calls().get(0).name());
        assertEquals(20, reply.calls().get(0).input().get("count").getAsInt());
        assertEquals("go_to", reply.calls().get(1).name());
        assertEquals(new ModelReply.Usage(182, 212, 2349, 0), reply.usage());
        assertEquals("claude-opus-5-5", reply.model());
        assertEquals("", reply.text());
    }

    @Test
    void textOnlyAnswerKeepsTheText() throws Exception {
        this.transport.ok("text-only");
        ModelReply reply = this.ask(false, TellModels.HAIKU);
        assertTrue(reply.calls().isEmpty());
        assertTrue(reply.text().startsWith("I'm not sure"));
    }

    @Test
    void refusalAndCutOff() {
        this.transport.ok("refusal").ok("max-tokens");
        assertEquals(TellFailure.Kind.REFUSAL, this.failure(true, TellModels.OPUS).kind());
        assertEquals(TellFailure.Kind.CUT_OFF, this.failure(true, TellModels.OPUS).kind());
    }

    @Test
    void unreadableAnswers() {
        this.transport.reply(200, "not json").reply(200, "[1,2]").reply(200, "{\"stop_reason\":\"tool_use\"}")
                .reply(200, "{\"content\":[{\"type\":\"tool_use\",\"name\":\"go_to\",\"input\":\"x\"}]}");
        for (int i = 0; i < 4; i++) {
            assertEquals(TellFailure.Kind.UNREADABLE, this.failure(false, TellModels.OPUS).kind());
        }
    }

    @Test
    void statusesWithoutRetry() {
        this.transport.reply(401, "{}").reply(402, "{}").reply(403, "{}").reply(404, "{}");
        assertEquals(TellFailure.Kind.BAD_KEY, this.failure(false, TellModels.OPUS).kind());
        assertEquals(TellFailure.Kind.BILLING, this.failure(false, TellModels.OPUS).kind());
        TellFailure forbidden = this.failure(false, TellModels.SONNET);
        assertEquals(TellFailure.Kind.NOT_ALLOWED, forbidden.kind());
        assertTrue(forbidden.getMessage().contains("Sonnet 5.5"));
        assertEquals(TellFailure.Kind.NOT_ALLOWED, this.failure(false, TellModels.OPUS).kind());
        assertEquals(4, this.transport.sent.size(), "no retries");
        assertTrue(this.sleeps.isEmpty());
    }

    @Test
    void rateLimitRetriesOnceOnlyForAShortWait() throws Exception {
        this.transport.reply(429, "{}", Map.of("retry-after", "2")).ok("follow-steve");
        assertEquals("follow", this.ask(false, TellModels.OPUS).calls().get(0).name());
        assertEquals(List.of(2000L), this.sleeps);

        this.transport.reply(429, "{}", Map.of("retry-after", "20"));
        TellFailure failure = this.failure(false, TellModels.OPUS);
        assertEquals(TellFailure.Kind.RATE_LIMIT, failure.kind());
        assertEquals(20, failure.retryAfterSeconds());
        assertTrue(failure.getMessage().contains("20 s"));
        assertEquals(3, this.transport.sent.size());

        this.transport.reply(429, "{}", Map.of("retry-after", "1")).reply(429, "{}", Map.of("retry-after", "1"));
        assertEquals(TellFailure.Kind.RATE_LIMIT, this.failure(false, TellModels.OPUS).kind());
        assertEquals(5, this.transport.sent.size(), "one retry only");
    }

    @Test
    void busyRetriesOnceAfterAPause() throws Exception {
        this.transport.reply(529, FakeTransport.fixture("error-overloaded")).ok("follow-steve");
        this.ask(false, TellModels.OPUS);
        assertEquals(List.of(AnthropicModel.BUSY_RETRY_MS), this.sleeps);

        this.transport.reply(500, "{}").reply(529, FakeTransport.fixture("error-overloaded"));
        assertEquals(TellFailure.Kind.BUSY, this.failure(false, TellModels.OPUS).kind());
        assertEquals(4, this.transport.sent.size());
    }

    @Test
    void badRequestRetriesOnceWithoutTheFallback() throws Exception {
        this.transport.reply(400, FakeTransport.fixture("error-invalid")).ok("follow-steve");
        this.ask(true, TellModels.OPUS);
        assertEquals(2, this.transport.sent.size());
        FakeTransport.Sent second = this.transport.sent.get(1);
        assertNull(second.headers().get("anthropic-beta"));
        assertFalse(JsonParser.parseString(second.body()).getAsJsonObject().has("fallbacks"));
        assertTrue(this.sleeps.isEmpty());
    }

    @Test
    void badRequestShowsTheProviderLineCut() {
        this.transport.reply(400, FakeTransport.fixture("error-invalid"));
        TellFailure failure = this.failure(false, TellModels.OPUS);
        assertEquals(TellFailure.Kind.BAD_REQUEST, failure.kind());
        assertTrue(failure.getMessage().startsWith("Anthropic turned the request down: messages.0.content"));
        assertTrue(failure.getMessage().endsWith("…"));
        assertTrue(failure.getMessage().length() <= "Anthropic turned the request down: ".length() + 120);
    }

    @Test
    void aKeyInAnErrorIsNeverShown() {
        this.transport.reply(400, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"bad "
                + KEY + "\"}}");
        TellFailure failure = this.failure(false, TellModels.OPUS);
        assertFalse(failure.getMessage().contains(KEY));
        assertFalse(failure.getMessage().contains("TESTKEY"));
    }

    @Test
    void offlineAndTimeout() {
        this.transport.fail(new ConnectException("refused")).fail(new HttpTimeoutException("slow")).fail(new IOException("dns"));
        assertEquals(TellFailure.Kind.OFFLINE, this.failure(false, TellModels.OPUS).kind());
        assertEquals(TellFailure.Kind.TIMEOUT, this.failure(false, TellModels.OPUS).kind());
        assertEquals(TellFailure.Kind.OFFLINE, this.failure(false, TellModels.OPUS).kind());
    }

    @Test
    void checkKeyIsAFreeModelsCall() throws Exception {
        this.transport.reply(200, "{\"data\":[]}").reply(401, "{}").reply(529, "{}");
        AnthropicModel model = this.model(true);
        assertTrue(model.checkKey(KEY));
        assertFalse(model.checkKey(KEY));
        assertEquals(TellFailure.Kind.BUSY, assertThrows(TellFailure.class, () -> model.checkKey(KEY)).kind());
        FakeTransport.Sent sent = this.transport.sent.get(0);
        assertEquals("GET", sent.method());
        assertEquals("/v1/models", sent.uri().getPath());
        assertEquals("limit=1", sent.uri().getQuery());
        assertNull(sent.body());
        assertNull(sent.headers().get("anthropic-beta"));
    }
}
