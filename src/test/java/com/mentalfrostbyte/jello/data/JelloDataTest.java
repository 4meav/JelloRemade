package com.mentalfrostbyte.jello.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JelloDataTest {
    @AfterEach
    void forget() {
        JelloData.useForTests(null, null, null, null);
    }

    /** One part entry of an index, for {@code bytes}. */
    static String entry(String kind, String file, byte[] bytes, String extra) {
        return "{\"kind\":\"" + kind + "\",\"file\":\"" + file + "\",\"sha256\":\"" + JelloData.sha256(bytes) + "\",\"size\":" + bytes.length
                + ",\"changed\":\"2026-12-22\"" + extra + "}";
    }

    static String index(int revision, String... entries) {
        return "{\"schema\":\"jello-data/1\",\"revision\":" + revision + ",\"published\":\"2026-12-22\",\"parts\":[" + String.join(",", entries) + "]}";
    }

    @Test
    void anIndexKeepsOnlyPartsThatPassTheChecks() {
        byte[] b = "{}".getBytes(StandardCharsets.UTF_8);
        String text = index(3,
                entry("addons", "addons-26.4.1.r3.json", b, ",\"minecraft\":\"26.4.1\",\"client_min\":\"6.0.0-beta.5\""),
                entry("news", "../news.r3.json", b, ""),
                entry("news", "a/news.r3.json", b, ""),
                entry("news", "a\\\\news.r3.json", b, ""),
                entry("notices", "jello-data.json", b, ""),
                "{\"kind\":\"lang\",\"file\":\"x.json\",\"sha256\":\"zz\",\"size\":2}",
                "{\"kind\":\"lang\",\"file\":\"y.json\",\"sha256\":\"" + JelloData.sha256(b) + "\",\"size\":0}",
                entry("someday", "later.r3.json", b, ",\"what\":1"));
        JelloData.Index index = JelloData.parseIndex(text);
        assertNotNull(index);
        assertEquals(3, index.revision());
        assertEquals(List.of("addons-26.4.1.r3.json", "later.r3.json"), index.parts().stream().map(JelloData.Part::file).toList());
        assertEquals("26.4.1", index.parts().get(0).str("minecraft"));
    }

    @Test
    void notAnIndexIsNull() {
        assertNull(JelloData.parseIndex("{\"schema\":\"jello-data/2\",\"parts\":[]}"));
        assertNull(JelloData.parseIndex("[1,2]"));
        assertNull(JelloData.parseIndex("not json {"));
    }

    @Test
    void aPartIsUsedOnlyWhenItsBytesMatch() {
        byte[] good = "hello".getBytes(StandardCharsets.UTF_8);
        JelloData.Part part = JelloData.parseIndex(index(1, entry("news", "news.r1.json", good, ""))).parts().get(0);
        assertArrayEquals(good, JelloData.verified(part, good));
        assertNull(JelloData.verified(part, "hellO".getBytes(StandardCharsets.UTF_8)));
        assertNull(JelloData.verified(part, "hello!".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void cachedPartsAreCheckedAgainstTheIndex(@TempDir Path dir) throws Exception {
        byte[] good = "{\"mods\":[]}".getBytes(StandardCharsets.UTF_8);
        JelloData.Index index = JelloData.parseIndex(index(2, entry("news", "news.r2.json", good, "")));
        JelloData.useForTests(dir, index, "6.0.0-beta.6", "26.4.1");
        JelloData.Part part = index.parts().get(0);
        assertNull(JelloData.cached(part));
        assertFalse(JelloData.present(part));

        Files.write(dir.resolve("news.r2.json"), "{\"mods\":[1]}".getBytes(StandardCharsets.UTF_8));
        assertNull(JelloData.cached(part), "a changed file is not used");

        JelloData.write(dir, "news.r2.json", good);
        assertArrayEquals(good, JelloData.cached(part));
        try (var files = Files.list(dir)) {
            assertTrue(files.noneMatch(f -> f.getFileName().toString().endsWith(".part")), "no .part file is left behind");
        }
    }

    @Test
    void versionsCompareLikeReleases() {
        assertTrue(JelloData.compareVersions("6.0.0-beta.5", "6.0.0-beta.4") > 0);
        assertTrue(JelloData.compareVersions("6.0.0-beta.10", "6.0.0-beta.9") > 0);
        assertTrue(JelloData.compareVersions("6.0.0", "6.0.0-beta.9") > 0);
        assertTrue(JelloData.compareVersions("6.0.1-beta.1", "6.0.0") > 0);
        assertTrue(JelloData.compareVersions("6.0.0-beta.2.1", "6.0.0-beta.2") > 0);
        assertEquals(0, JelloData.compareVersions("v6.0", "6.0.0"));
        assertTrue(JelloData.atLeast("6.0.0-beta.5", ""));
        assertTrue(JelloData.atLeast("6.0.0-beta.5", "6.0.0-beta.5"));
        assertFalse(JelloData.atLeast("6.0.0-beta.5", "6.0.0-beta.6"));
    }

    @Test
    void anAddOnListNeedsANewEnoughClient() {
        byte[] b = "{}".getBytes(StandardCharsets.UTF_8);
        JelloData.Index index = JelloData.parseIndex(index(4,
                entry("addons", "addons-26.3.r4.json", b, ",\"minecraft\":\"26.3\""),
                entry("addons", "addons-26.4.1.r4.json", b, ",\"minecraft\":\"26.4.1\",\"client_min\":\"6.0.0-beta.6\"")));
        JelloData.useForTests(null, index, "6.0.0-beta.5", "26.4.1");
        assertNull(JelloData.addonsFor("26.4.1"));
        assertEquals("addons-26.3.r4.json", JelloData.addonsFor("26.3").file());
        JelloData.useForTests(null, index, "6.0.0-beta.6", "26.4.1");
        assertEquals("addons-26.4.1.r4.json", JelloData.addonsFor("26.4.1").file());
    }

    @Test
    void partsSitNextToTheIndex() {
        assertEquals("https://github.com/4meav/JelloRemade/releases/download/data/news.r3.json",
                JelloData.partUrl(JelloData.DEFAULT_URL, "news.r3.json"));
        assertEquals("file:///D:/data/news.r3.json", JelloData.partUrl("file:///D:/data/jello-data.json", "news.r3.json"));
    }
}
