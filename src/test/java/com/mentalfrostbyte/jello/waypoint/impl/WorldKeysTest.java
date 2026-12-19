package com.mentalfrostbyte.jello.waypoint.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Singleplayer keys follow the save folder; old data moves only when it can only be this world's. */
class WorldKeysTest {
    @TempDir
    Path game;

    private final Map<String, String> names = new HashMap<>();

    private Path jello() {
        return this.game.resolve("jello");
    }

    private Path save(String folder, String name) throws IOException {
        Path dir = this.game.resolve("saves").resolve(folder);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("level.dat"), "");
        this.names.put(folder, name);
        return dir;
    }

    private String key(Path save) {
        return WorldKeys.local(this.jello(), save, this.names.get(save.getFileName().toString()),
                dir -> this.names.get(dir.getFileName().toString()));
    }

    /** Maps, waypoints and the timeline kept under {@code key}. */
    private void data(String key, String marker) throws IOException {
        for (Path[] place : WorldKeys.places(this.jello(), key, key)) {
            if (place[0].getFileName().toString().endsWith(".json")) {
                Files.createDirectories(place[0].getParent());
                Files.writeString(place[0], marker);
            } else {
                Files.createDirectories(place[0]);
                Files.writeString(place[0].resolve("marker"), marker);
            }
        }
    }

    private String marker(String key) throws IOException {
        String out = null;
        for (Path[] place : WorldKeys.places(this.jello(), key, key)) {
            Path file = place[0].getFileName().toString().endsWith(".json") ? place[0] : place[0].resolve("marker");
            if (!Files.exists(file)) {
                return null;
            }
            String read = Files.readString(file);
            assertTrue(out == null || out.equals(read), "places disagree");
            out = read;
        }
        return out;
    }

    @Test
    void aWorldInAFolderOfItsNameKeepsItsKey() throws IOException {
        Path save = this.save("New World", "New World");
        this.data("local/New World", "a");
        assertEquals("local/New World", this.key(save));
        assertEquals("a", this.marker("local/New World"));
    }

    @Test
    void aRenamedWorldTakesItsDataToItsFolderKey() throws IOException {
        Path save = this.save("New World", "My Base");
        this.save("Other", "Other");
        this.data("local/My Base", "base");
        assertEquals("local/New World", this.key(save));
        assertEquals("base", this.marker("local/New World"));
        assertEquals(null, this.marker("local/My Base"));
        // the next open finds it where it is
        assertEquals("local/New World", this.key(save));
        assertEquals("base", this.marker("local/New World"));
    }

    @Test
    void twoWorldsWithOneNameLeaveTheSharedDataAlone() throws IOException {
        Path first = this.save("New World", "New World");
        Path second = this.save("New World (1)", "New World");
        this.data("local/New World", "shared");
        assertEquals("local/New World (1)", this.key(second));
        assertEquals(null, this.marker("local/New World (1)"));
        assertEquals("local/New World", this.key(first));
        assertEquals("shared", this.marker("local/New World"));
    }

    @Test
    void dataAlreadyUnderTheFolderKeyIsNeverOverwritten() throws IOException {
        Path save = this.save("Base", "Base 2");
        this.data("local/Base", "folder");
        this.data("local/Base 2", "name");
        assertEquals("local/Base", this.key(save));
        assertEquals("folder", this.marker("local/Base"));
        assertEquals("name", this.marker("local/Base 2"));
    }

    @Test
    void anUnreadableSaveDoesNotCountAsTheSameName() throws IOException {
        Path save = this.save("World A", "Camp");
        Path broken = this.game.resolve("saves").resolve("Broken");
        Files.createDirectories(broken);
        Files.writeString(broken.resolve("level.dat"), "");
        this.data("local/Camp", "camp");
        assertEquals("local/World A", this.key(save));
        assertEquals("camp", this.marker("local/World A"));
        assertFalse(Files.exists(this.jello().resolve("atlas").resolve("local_Camp")));
    }
}
