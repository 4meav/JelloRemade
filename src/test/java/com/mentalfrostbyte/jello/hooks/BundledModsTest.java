package com.mentalfrostbyte.jello.hooks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BundledModsTest {
    private static Map<String, String> parse(String json) {
        return BundledMods.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsIdAndFileOfEveryMod() {
        Map<String, String> files = parse("{\"schema\":1,\"mods\":[{\"id\":\"sodium\",\"file\":\"sodium-a.jar\",\"sha256\":\"x\"},"
                + "{\"id\":\"nuit\",\"file\":\"nuit-b.jar\",\"requires\":[]}]}");
        assertEquals(Map.of("sodium", "sodium-a.jar", "nuit", "nuit-b.jar"), files);
        assertTrue(BundledMods.listed(files, "sodium", "sodium-a.jar"));
        assertFalse(BundledMods.listed(files, "sodium", "sodium-other.jar"));
        assertFalse(BundledMods.listed(files, "lithium", "sodium-a.jar"));
    }

    @Test
    void brokenManifestListsNothing() {
        assertTrue(parse("not json").isEmpty());
        assertTrue(parse("{\"mods\":[{\"id\":\"sodium\"}]}").isEmpty());
    }
}
