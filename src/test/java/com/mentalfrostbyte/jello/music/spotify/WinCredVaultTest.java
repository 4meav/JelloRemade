package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.vault.WinCredVault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Writes, reads and deletes one throwaway entry in Windows Credential Manager. It touches the real vault, so it runs
 * only when asked: {@code JELLO_TEST_WINCRED=1 gradlew test --tests '*WinCredVaultTest'}.
 */
@EnabledOnOs(OS.WINDOWS)
@EnabledIfEnvironmentVariable(named = "JELLO_TEST_WINCRED", matches = "1")
class WinCredVaultTest {
    @Test
    void roundTrip() {
        WinCredVault vault = WinCredVault.tryCreate();
        assertNotNull(vault);
        String target = "Jello/spotify-test/" + System.nanoTime();
        try {
            assertNull(vault.read(target));
            assertTrue(vault.write(target, "refresh-é-1"));
            assertEquals("refresh-é-1", vault.read(target));
            assertTrue(vault.write(target, "refresh-2"));
            assertEquals("refresh-2", vault.read(target));
        } finally {
            assertTrue(vault.delete(target));
        }
        assertNull(vault.read(target));
        assertTrue(vault.delete(target), "deleting what isn't there is fine");
    }
}
