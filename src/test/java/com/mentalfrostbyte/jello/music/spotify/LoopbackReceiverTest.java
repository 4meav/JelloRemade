package com.mentalfrostbyte.jello.music.spotify;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoopbackReceiverTest {
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String url) throws Exception {
        return this.http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void takesOneRedirectOnlyOnLoopback() throws Exception {
        try (LoopbackReceiver r = LoopbackReceiver.start(0, "s1", 60_000)) {
            assertTrue(r.redirectUri().startsWith("http://127.0.0.1:"));
            assertTrue(r.redirectUri().endsWith("/callback"));
            assertEquals(404, this.get("http://127.0.0.1:" + r.port() + "/favicon.ico").statusCode());
            assertFalse(r.result().isDone(), "other paths don't end the wait");
            HttpResponse<String> page = this.get(r.redirectUri() + "?code=abc%2Fdef&state=s1");
            assertEquals(200, page.statusCode());
            assertTrue(page.body().contains("go back to the game"));
            LoopbackReceiver.Result result = r.result().get(5, TimeUnit.SECONDS);
            assertTrue(result.ok());
            assertEquals("abc/def", result.code());
            Thread.sleep(200);
            assertThrows(IOException.class, () -> this.get(r.redirectUri() + "?code=again&state=s1"), "single shot: closed after one");
        }
    }

    @Test
    void stateMismatchIsNotOk() throws Exception {
        try (LoopbackReceiver r = LoopbackReceiver.start(0, "expected", 60_000)) {
            this.get(r.redirectUri() + "?code=abc&state=forged");
            LoopbackReceiver.Result result = r.result().get(5, TimeUnit.SECONDS);
            assertFalse(result.ok());
            assertFalse(result.stateMatched());
        }
    }

    @Test
    void deniedOnSpotifysPage() throws Exception {
        try (LoopbackReceiver r = LoopbackReceiver.start(0, "s", 60_000)) {
            HttpResponse<String> page = this.get(r.redirectUri() + "?error=access_denied&state=s");
            assertTrue(page.body().contains("didn't connect"));
            LoopbackReceiver.Result result = r.result().get(5, TimeUnit.SECONDS);
            assertEquals("access_denied", result.error());
            assertNull(result.code());
        }
    }

    @Test
    void timesOutAndCancels() throws Exception {
        try (LoopbackReceiver r = LoopbackReceiver.start(0, "s", 300)) {
            assertTrue(r.result().get(5, TimeUnit.SECONDS).timedOut());
        }
        LoopbackReceiver r = LoopbackReceiver.start(0, "s", 60_000);
        r.close();
        assertTrue(r.result().get(1, TimeUnit.SECONDS).timedOut());
    }

    @Test
    void fallsBackToAnyPortWhenThePreferredOneIsBusy() throws Exception {
        try (LoopbackReceiver first = LoopbackReceiver.start(0, "a", 60_000);
             LoopbackReceiver second = LoopbackReceiver.start(first.port(), "b", 60_000)) {
            assertTrue(second.port() != first.port());
        }
    }
}
