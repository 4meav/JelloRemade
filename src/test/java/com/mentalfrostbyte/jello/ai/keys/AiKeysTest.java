package com.mentalfrostbyte.jello.ai.keys;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiKeysTest {
    @Test
    void onlyTheUntouchedOldKeysMove() {
        assertTrue(AiKeys.oldKeys("key.keyboard.y", "key.keyboard.j"));
        assertFalse(AiKeys.oldKeys("key.keyboard.k", "key.keyboard.j"), "the player chose the Hub's key");
        assertFalse(AiKeys.oldKeys("key.keyboard.y", "key.keyboard.unknown"), "the player took Friends off J");
        assertFalse(AiKeys.oldKeys("key.keyboard.j", "key.keyboard.y"), "already the new way round");
    }
}
