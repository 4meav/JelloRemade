package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Build a module's calls: the script streams into the code panel from Anthropic and from Chat Completions. */
class ModelCallStreamTest {
    private static final String ANTHROPIC_STREAM = """
            event: message_start
            data: {"type":"message_start","message":{"model":"claude-opus-5-5","usage":{"input_tokens":120,"cache_read_input_tokens":900,"output_tokens":1}}}

            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"```jello\\nmodule"}}

            event: ping
            data: {"type":"ping"}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":" \\"Auto Apple\\" in Player\\n```"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":40}}

            event: message_stop
            data: {"type":"message_stop"}
            """;
    private static final String CHAT_STREAM = """
            data: {"model":"llama3.1:8b","choices":[{"delta":{"role":"assistant","content":"```jello\\n"}}]}

            data: {"model":"llama3.1:8b","choices":[{"delta":{"content":"module"},"finish_reason":null}]}

            data: {"model":"llama3.1:8b","choices":[{"delta":{},"finish_reason":"stop"}]}

            data: {"model":"llama3.1:8b","choices":[],"usage":{"prompt_tokens":300,"completion_tokens":12}}

            data: [DONE]
            """;

    private static ModelCall call(List<String> seen) {
        return new ModelCall("sys", List.of(), List.of(ModelCall.Turn.user("Write the script.")), 4096, seen::add);
    }

    @Test
    void anthropicStreamsTextSoFarAndCountsTheUsage() throws Exception {
        FakeTransport transport = new FakeTransport().reply(200, ANTHROPIC_STREAM);
        List<String> seen = new ArrayList<>();
        ModelReply reply = new AnthropicModel(transport, () -> true, ms -> { }).call("sk-ant-test", "claude-opus-5-5", call(seen));

        assertEquals(List.of("```jello\nmodule", "```jello\nmodule \"Auto Apple\" in Player\n```"), seen);
        assertEquals("```jello\nmodule \"Auto Apple\" in Player\n```", reply.text());
        assertEquals("end_turn", reply.stopReason());
        assertEquals(new ModelReply.Usage(120, 40, 900, 0), reply.usage());
        JsonObject body = JsonParser.parseString(transport.sent.get(0).body()).getAsJsonObject();
        assertTrue(body.get("stream").getAsBoolean());
        assertEquals("sys", body.getAsJsonArray("system").get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void aStreamThatStopsForTokensIsCutOff() {
        String cut = ANTHROPIC_STREAM.replace("\"end_turn\"", "\"max_tokens\"");
        FakeTransport transport = new FakeTransport().reply(200, cut);
        TellFailure failure = assertThrows(TellFailure.class, () ->
                new AnthropicModel(transport, () -> false, ms -> { }).call("k", "claude-opus-5-5", call(new ArrayList<>())));
        assertEquals(TellFailure.Kind.CUT_OFF, failure.kind());
    }

    @Test
    void aStreamThatBreaksOffWithoutAStopIsUnreadable() {
        String broken = ANTHROPIC_STREAM.substring(0, ANTHROPIC_STREAM.indexOf("event: message_delta"));
        FakeTransport transport = new FakeTransport().reply(200, broken);
        TellFailure failure = assertThrows(TellFailure.class, () ->
                new AnthropicModel(transport, () -> false, ms -> { }).call("k", "claude-opus-5-5", call(new ArrayList<>())));
        assertEquals(TellFailure.Kind.UNREADABLE, failure.kind());
    }

    @Test
    void anErrorStatusIsNotStreamedAndFailsAsUsual() {
        FakeTransport transport = new FakeTransport().reply(401, "{\"error\":{\"message\":\"bad key\"}}");
        List<String> seen = new ArrayList<>();
        TellFailure failure = assertThrows(TellFailure.class, () ->
                new AnthropicModel(transport, () -> false, ms -> { }).call("k", "claude-opus-5-5", call(seen)));
        assertEquals(TellFailure.Kind.BAD_KEY, failure.kind());
        assertTrue(seen.isEmpty());
    }

    @Test
    void chatCompletionsStreamWithUsageInTheLastChunk() throws Exception {
        FakeTransport transport = new FakeTransport().reply(200, CHAT_STREAM);
        List<String> seen = new ArrayList<>();
        ModelReply reply = new OllamaModel(transport, () -> OllamaModel.DEFAULT_BASE, ms -> { }).call(null, "llama3.1:8b", call(seen));

        assertEquals(List.of("```jello\n", "```jello\nmodule"), seen);
        assertEquals("stop", reply.stopReason());
        assertEquals(300, reply.usage().inputTokens());
        assertEquals(12, reply.usage().outputTokens());
        JsonObject body = JsonParser.parseString(transport.sent.get(0).body()).getAsJsonObject();
        assertTrue(body.get("stream").getAsBoolean());
        assertTrue(body.getAsJsonObject("stream_options").get("include_usage").getAsBoolean());
        assertTrue(transport.sent.get(0).uri().toString().endsWith("/v1/chat/completions"));
    }

    @Test
    void aCallWithoutOnTextIsNotStreamed() throws Exception {
        FakeTransport transport = new FakeTransport().reply(200, "{\"model\":\"claude-opus-5-5\",\"stop_reason\":\"end_turn\","
                + "\"content\":[{\"type\":\"text\",\"text\":\"hi\"}],\"usage\":{\"input_tokens\":3,\"output_tokens\":1}}");
        ModelCall plain = new ModelCall("sys", List.of(), List.of(ModelCall.Turn.user("a")), 100, null);
        ModelReply reply = new AnthropicModel(transport, () -> false, ms -> { }).call("k", "claude-opus-5-5", plain);
        assertEquals("hi", reply.text());
        JsonObject body = JsonParser.parseString(transport.sent.get(0).body()).getAsJsonObject();
        assertTrue(body.get("stream") == null);
    }
}
