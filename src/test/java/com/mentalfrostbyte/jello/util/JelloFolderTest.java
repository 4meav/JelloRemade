package com.mentalfrostbyte.jello.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The move of {@code sigma5/} to {@code jello/}. The launcher's {@code folder.rs} has the same rules and tests. */
class JelloFolderTest {
    @TempDir
    Path game;

    private Path old;
    private Path now;

    @BeforeEach
    void folders() {
        this.old = this.game.resolve(JelloFolder.OLD_NAME);
        this.now = this.game.resolve(JelloFolder.NAME);
    }

    private static void put(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test
    void onlyTheOldFolderIsRenamed() throws IOException {
        put(this.old.resolve("config.json"), "mine");
        put(this.old.resolve("profiles/Default.profile"), "p");

        assertEquals(this.now, JelloFolder.settle(this.game));
        assertFalse(Files.exists(this.old));
        assertEquals("mine", Files.readString(this.now.resolve("config.json")));
        assertEquals("p", Files.readString(this.now.resolve("profiles/Default.profile")));
    }

    @Test
    void onlyTheNewFolderOrNeitherIsLeftAlone() throws IOException {
        assertEquals(this.now, JelloFolder.settle(this.game));
        assertFalse(Files.exists(this.now));

        put(this.now.resolve("config.json"), "mine");
        assertEquals(this.now, JelloFolder.settle(this.game));
        assertEquals("mine", Files.readString(this.now.resolve("config.json")));
    }

    @Test
    void bothKeepsTheNewOneAndNeverTouchesTheOld() throws IOException {
        put(this.now.resolve("config.json"), "new");
        put(this.old.resolve("config.json"), "old");
        put(this.old.resolve("hud.json"), "old hud");

        assertEquals(this.now, JelloFolder.settle(this.game));
        assertEquals("new", Files.readString(this.now.resolve("config.json")));
        assertEquals("old", Files.readString(this.old.resolve("config.json")));
        assertTrue(Files.exists(this.old.resolve("hud.json")));
        assertFalse(Files.exists(this.now.resolve("hud.json")));
    }

    @Test
    void aNewFolderWithOnlyMapsAndStudioTakesTheOldFilesIn() throws IOException {
        put(this.now.resolve("maps/tile.png"), "tile");
        put(this.now.resolve("plugins/a.json"), "new a");
        put(this.old.resolve("config.json"), "mine");
        put(this.old.resolve("atlas/w/r.bin"), "region");
        put(this.old.resolve("plugins/a.json"), "old a");
        put(this.old.resolve("plugins/b.json"), "b");

        assertEquals(this.now, JelloFolder.settle(this.game));
        assertEquals("mine", Files.readString(this.now.resolve("config.json")));
        assertEquals("region", Files.readString(this.now.resolve("atlas/w/r.bin")));
        assertEquals("tile", Files.readString(this.now.resolve("maps/tile.png")));
        assertEquals("b", Files.readString(this.now.resolve("plugins/b.json")));
        // a file both have: neither is lost
        assertEquals("new a", Files.readString(this.now.resolve("plugins/a.json")));
        assertEquals("old a", Files.readString(this.old.resolve("plugins/a.json")));
        assertFalse(Files.exists(this.old.resolve("atlas")));
        assertFalse(Files.exists(this.old.resolve("config.json")));
        assertEquals(this.now, JelloFolder.settle(this.game));
    }

    /** Windows refuses to rename a folder while a file in it is open. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @EnabledOnOs(OS.WINDOWS)
    void aFailedMoveUsesTheOldFolderAndTheNextStartTriesAgain(boolean both) throws IOException {
        put(this.old.resolve("config.json"), "mine");
        put(this.old.resolve("atlas/r.bin"), "region");
        put(this.old.resolve("hud.json"), "hud");
        if (both) {
            put(this.now.resolve("maps/tile.png"), "tile");
        }

        try (InputStream open = Files.newInputStream(this.old.resolve("atlas/r.bin"))) {
            assertEquals('r', open.read());
            assertEquals(this.old, JelloFolder.settle(this.game));
            for (String left : new String[]{"config.json", "hud.json", "atlas/r.bin"}) {
                assertTrue(Files.exists(this.old.resolve(left)), left + " is still in the old folder");
            }
        }

        assertEquals(this.now, JelloFolder.settle(this.game));
        assertFalse(Files.exists(this.old));
        assertEquals("region", Files.readString(this.now.resolve("atlas/r.bin")));
    }

    @Test
    void anotherGameFoldersSetupIsFoundUnderEitherName() throws IOException {
        put(this.old.resolve("config.json"), "old");
        assertEquals(this.old, JelloFolder.in(this.game));
        put(this.now.resolve("config.json"), "new");
        assertEquals(this.now, JelloFolder.in(this.game));
    }
}
