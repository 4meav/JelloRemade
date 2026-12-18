package com.mentalfrostbyte.jello.ai.tell;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** HTTPS anywhere, plain HTTP only to this computer. */
class TellAddressTest {

    @Test
    void httpsAnywhere() {
        assertEquals("https://api.openai.com/v1", TellAddress.clean(" https://api.openai.com/v1/ "));
        assertEquals("https://openrouter.ai/api/v1", TellAddress.clean("https://openrouter.ai/api/v1"));
    }

    @Test
    void plainHttpOnlyToThisComputer() {
        assertEquals("http://127.0.0.1:11434", TellAddress.clean("http://127.0.0.1:11434/"));
        assertEquals("http://localhost:1234/v1", TellAddress.clean("http://localhost:1234/v1"));
        assertEquals("http://[::1]:11434", TellAddress.clean("http://[::1]:11434"));
        assertEquals("http://127.4.5.6:8080", TellAddress.clean("http://127.4.5.6:8080"));
        assertNull(TellAddress.clean("http://192.168.1.20:11434"), "another computer on the network");
        assertNull(TellAddress.clean("http://example.com/v1"));
        assertNull(TellAddress.clean("http://127.0.0.1.example.com/v1"), "a name that starts like loopback");
        assertNull(TellAddress.clean("http://localhost.example.com"));
        assertNull(TellAddress.clean("http://0.0.0.0:11434"));
    }

    @Test
    void refusesOddAddresses() {
        assertNull(TellAddress.clean(null));
        assertNull(TellAddress.clean(""));
        assertNull(TellAddress.clean("api.openai.com/v1"), "no scheme");
        assertNull(TellAddress.clean("ftp://example.com"));
        assertNull(TellAddress.clean("https://user:pass@example.com/v1"), "no credentials in the address");
        assertNull(TellAddress.clean("https://example.com/v1?key=x"));
        assertNull(TellAddress.clean("https://exa mple.com"));
    }

    @Test
    void resolveAndShown() {
        assertEquals(URI.create("https://api.openai.com/v1/models"), TellAddress.resolve("https://api.openai.com/v1/", "/models"));
        assertNull(TellAddress.resolve("http://example.com", "/models"));
        assertEquals("openrouter.ai", TellAddress.shown("https://openrouter.ai/api/v1"));
        assertEquals("127.0.0.1:11434", TellAddress.shown("http://127.0.0.1:11434"));
    }

    @Test
    void loopbackIsDecidedWithoutALookup() {
        assertTrue(TellAddress.loopback("127.0.0.1"));
        assertTrue(TellAddress.loopback("LOCALHOST"));
        assertTrue(TellAddress.loopback("[::1]"));
        assertFalse(TellAddress.loopback("127.0.0.256"));
        assertFalse(TellAddress.loopback("127.0.0"));
        assertFalse(TellAddress.loopback("10.0.0.1"));
        assertFalse(TellAddress.loopback(null));
    }
}
