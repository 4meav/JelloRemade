package com.mentalfrostbyte.jello.ai.tell;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TellKeyTest {
    private static final String KEY = AnthropicModelTest.KEY;

    @Test
    void formatCheck() {
        assertTrue(TellKey.looksRight(KEY));
        assertFalse(TellKey.looksRight(null));
        assertFalse(TellKey.looksRight("sk-ant-short"));
        assertFalse(TellKey.looksRight("sk-proj-" + "x".repeat(40)));
        assertFalse(TellKey.looksRight("sk-ant-" + "x".repeat(20) + " " + "x".repeat(20)));
        assertEquals(KEY, TellKey.clean("  " + KEY + "\r\n"));
    }

    @Test
    void maskShowsThePrefixAndTheLastFour() {
        assertEquals("sk-ant-…TKEY", TellKey.mask(KEY));
        assertEquals("", TellKey.mask(null));
        assertFalse(TellKey.mask(KEY).contains("TESTKEYTESTKEY"));
    }

    @Test
    void redactRemovesKeysFromText() {
        assertEquals("key sk-ant-… was bad", TellKey.redact("key " + KEY + " was bad"));
        assertEquals("", TellKey.redact(null));
        TellFailure failure = new TellFailure(TellFailure.Kind.BAD_REQUEST, "x " + KEY, "y " + KEY);
        assertFalse(failure.getMessage().contains(KEY));
        assertFalse(failure.title().contains(KEY));
        assertFalse(failure.detail().contains(KEY));
        assertNull(failure.getCause());
        assertEquals(0, failure.getStackTrace().length, "no stack trace to leak through a log");
    }

    @Test
    void memoryStore() {
        MemorySecretStore store = new MemorySecretStore();
        assertNull(store.read(TellKey.TARGET));
        assertTrue(store.write(TellKey.TARGET, KEY));
        assertEquals(KEY, store.read(TellKey.TARGET));
        assertFalse(store.toString().contains(KEY));
        store.delete(TellKey.TARGET);
        assertNull(store.read(TellKey.TARGET));
        assertFalse(store.persistent());
    }

    @Test
    void modelsAndPrices() {
        assertSame(TellModels.HAIKU, TellModels.DEFAULT, "Haiku 5.5 by default");
        assertSame(TellModels.SONNET, TellModels.byId("claude-sonnet-5-5"));
        assertNull(TellModels.byId("claude-sonnet-5"));
        assertSame(TellModels.DEFAULT, TellModels.orDefault("gpt-something"));
        ModelReply.Usage usage = new ModelReply.Usage(1_000_000, 1_000_000, 1_000_000, 1_000_000);
        assertEquals(4.00 + 20.00 + 0.20 + 5.00, TellModels.cost(TellModels.OPUS, usage), 1e-9);
        assertEquals(0.10 + 0.50 + 0.01 + 0.125, TellModels.cost(TellModels.HAIKU, usage), 1e-9);
        assertTrue(TellModels.OPUS.refusalFallback());
        assertFalse(TellModels.HAIKU.refusalFallback());
    }

    @Test
    void oneLineText() {
        assertEquals("a b c", TellText.oneLine(" a\n\nb\tc ", 10));
        assertEquals("abcd…", TellText.oneLine("abcdefgh", 5));
        assertEquals("abcde", TellText.cut("abcdefgh", 5));
    }

    @Test
    void otherProvidersKeys() {
        String key = OpenAiModelTest.KEY;
        assertTrue(TellKey.looksRight(TellProvider.OPENAI, key));
        assertFalse(TellKey.looksRight(TellProvider.OPENAI, "short"));
        assertFalse(TellKey.looksRight(TellProvider.OPENAI, "has a space in it"));
        assertFalse(TellKey.looksRight(TellProvider.ANTHROPIC, key), "Anthropic keeps its own check");
        assertEquals("sk-…NKEY", TellKey.mask(key));
        assertEquals(TellKey.TARGET, TellKey.target(TellProvider.ANTHROPIC));
        assertEquals("Jello/tell-jello/openai", TellKey.target(TellProvider.OPENAI));
        assertNull(TellKey.target(TellProvider.OLLAMA));
    }

    @Test
    void redactsOtherKeyShapes() {
        String said = TellKey.redact("bad key sk-or-v1-abcdef0123456789 and gsk_abcdefghijkl and Bearer abc.def.ghi-jkl");
        assertFalse(said.contains("abcdef0123456789"));
        assertFalse(said.contains("gsk_abcdefghijkl"));
        assertFalse(said.contains("abc.def.ghi-jkl"));
        assertEquals("key … here", TellKey.redact("key plainsecret123 here", "plainsecret123"));
    }
}
