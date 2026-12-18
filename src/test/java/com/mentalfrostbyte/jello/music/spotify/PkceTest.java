package com.mentalfrostbyte.jello.music.spotify;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PkceTest {
    @Test
    void rfc7636AppendixB() {
        // RFC 7636 appendix B: the S256 challenge of the example verifier
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
    }

    @Test
    void verifierIsSixtyFourUnreservedCharacters() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String v = Pkce.verifier();
            assertEquals(64, v.length());
            assertTrue(v.matches("[A-Za-z0-9_-]+"), v);
            assertTrue(seen.add(v), "verifiers repeat");
        }
    }

    @Test
    void stateIsRandomAndUrlSafe() {
        String a = Pkce.state();
        String b = Pkce.state();
        assertTrue(a.matches("[A-Za-z0-9_-]{22}"));
        assertTrue(!a.equals(b));
    }
}
