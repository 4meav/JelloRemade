package com.mentalfrostbyte.jello.music.spotify;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIdsAndPolicyTest {
    @Test
    void clientIdChecks() {
        assertEquals(ClientIds.Check.EMPTY, ClientIds.check("  "));
        assertEquals(ClientIds.Check.OK, ClientIds.check("4f9c2a8d0b6e41c3a5d7f1e2b9c07e21"));
        assertEquals(ClientIds.Check.OK, ClientIds.check(" Client ID: 4F9C2A8D0B6E41C3A5D7F1E2B9C07E21 "));
        assertEquals(ClientIds.Check.OK, ClientIds.check("\"4f9c2a8d0b6e41c3a5d7f1e2b9c07e21\""));
        assertEquals(ClientIds.Check.WRONG, ClientIds.check("4f9c2a8d0b6e41c3a5d7f1e2b9c07e2"));
        assertEquals(ClientIds.Check.WRONG, ClientIds.check("4f9c2a8d0b6e41c3a5d7f1e2b9c07ezz"));
        assertEquals("4f9c…7e21", ClientIds.mask("4f9c2a8d0b6e41c3a5d7f1e2b9c07e21"));
    }

    @Test
    void pollsEverySecondWhileAScreenShowsSpotify() {
        long now = 1_000_000;
        assertEquals(1000, PollPolicy.interval(now, now - 100, 0, 4, 0, 0, 0));
        // a long pause doesn't slow the open screen down
        assertEquals(1000, PollPolicy.interval(now, now - 100, now - 100, 4, now - 600_000, 0, 0));
    }

    @Test
    void hudUsesTheSettingAndSlowsDownWhenIdle() {
        long now = 1_000_000;
        assertEquals(4000, PollPolicy.interval(now, 0, now - 10, 4, 0, 0, 0));
        assertEquals(2000, PollPolicy.interval(now, 0, now - 10, 2, 0, 0, 0));
        assertEquals(10_000, PollPolicy.interval(now, 0, now - 10, 10, 0, 0, 0));
        assertEquals(4000, PollPolicy.interval(now, 0, now - 10, 7, 0, 0, 0)); // unknown setting: the default
        assertEquals(4000, PollPolicy.interval(now, 0, now - 10, 4, now - 30_000, 0, 0));
        assertEquals(15_000, PollPolicy.interval(now, 0, now - 10, 4, now - 61_000, 0, 0));
        assertEquals(30_000, PollPolicy.interval(now, 0, now - 10, 4, 0, now - 301_000, 0));
    }

    @Test
    void stopsWhenHiddenOrInTheBackground() {
        long now = 1_000_000;
        assertEquals(-1, PollPolicy.interval(now, 0, 0, 4, 0, 0, 0));
        assertEquals(-1, PollPolicy.interval(now, now - 5000, now - 5000, 4, 0, 0, 0));
        assertEquals(4000, PollPolicy.interval(now, 0, now - 10, 4, 0, 0, now - 60_000));
        assertEquals(-1, PollPolicy.interval(now, now - 10, now - 10, 4, 0, 0, now - 121_000));
    }

    @Test
    void backsOffTwoFourEightThirty() {
        assertEquals(2000, PollPolicy.backoff(1));
        assertEquals(4000, PollPolicy.backoff(2));
        assertEquals(8000, PollPolicy.backoff(3));
        assertEquals(30_000, PollPolicy.backoff(4));
        assertEquals(30_000, PollPolicy.backoff(9));
    }
}
