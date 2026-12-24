package com.mentalfrostbyte.jello.plugin.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The store's list: what is read, and what is left out. */
class StoreCatalogueTest {
    private static final Path DATA = Path.of("launcher", "release", "data");

    static JsonObject entry() {
        return JsonParser.parseString("""
                {"id": "my-plugin", "title": "My Plugin", "summary": "Does things", "author": "Me", "version": "1.0.0", "minecraft": "26.4.1",
                 "jello_min": "6.0.0-beta.5", "plugin_api": 2, "file": "my-plugin-1.0.0.jar",
                 "url": "https://github.com/me/my-plugin/releases/download/v1/my-plugin-1.0.0.jar", "sha256": "%s", "size": 10,
                 "license": "MIT", "page": "https://github.com/me/my-plugin", "legit_safe": true, "someday": 1}""".formatted("aB".repeat(32))).getAsJsonObject();
    }

    static JsonObject with(String field, Object value) {
        JsonObject o = entry();
        if (value == null) {
            o.remove(field);
        } else if (value instanceof Number n) {
            o.addProperty(field, n);
        } else {
            o.addProperty(field, value.toString());
        }
        return o;
    }

    static StoreCatalogue parse(JsonElement... entries) {
        StringBuilder text = new StringBuilder("{\"schema\": \"jello-plugins/1\", \"plugins\": [");
        for (int i = 0; i < entries.length; i++) {
            text.append(i == 0 ? "" : ",").append(entries[i]);
        }
        return StoreCatalogue.parse(text.append("]}").toString().getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aGoodEntryIsRead() {
        StoreListing listing = parse(entry()).listings().getFirst();
        assertEquals("My Plugin", listing.title());
        assertEquals("ab".repeat(32), listing.sha256());
        assertEquals(10, listing.size());
        assertEquals("", listing.notes());
        assertTrue(listing.legitSafe());
        assertFalse(parse(with("legit_safe", null)).listings().getFirst().legitSafe());
    }

    @Test
    void whatTheStoresScreenShowsMayBeLeftOut() {
        StoreListing bare = parse(entry()).listings().getFirst();
        assertEquals("", bare.kind() + bare.icon() + bare.about() + bare.changes());
        assertTrue(bare.uses().isEmpty() && !bare.featured());

        JsonObject o = with("kind", "World");
        o.addProperty("about", "What it does.");
        o.addProperty("featured", true);
        o.add("uses", JsonParser.parseString("[\"atlas\", 5, {}, \"atlas\", \"Offline\", \"no spaces\"]"));
        StoreListing full = parse(o).listings().getFirst();
        assertEquals("world", full.kind());
        assertEquals("What it does.", full.about());
        assertTrue(full.featured());
        assertEquals(List.of("atlas", "offline"), full.uses());
        assertTrue(parse(with("about", "x".repeat(2001)), with("changes", "two\nlines")).listings().isEmpty());
    }

    @Test
    void anotherFileIsNotAList() {
        for (String text : List.of("not json {", "[]", "{}", "{\"schema\":\"jello-plugins/2\",\"plugins\":[]}")) {
            assertNull(StoreCatalogue.parse(text.getBytes(StandardCharsets.UTF_8)), text);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "title", "summary", "author", "version", "minecraft", "plugin_api", "file", "url", "sha256", "size", "license", "page"})
    void anEntryWithoutAFieldIsLeftOutAndTheOthersStay(String field) {
        JsonObject other = with("id", "other");
        assertEquals(Set.of("other"), parse(with(field, null), other).ids());
    }

    @Test
    void oddValuesAreLeftOut() {
        assertTrue(parse(JsonParser.parseString("5"), JsonParser.parseString("null"), with("id", "../x"), with("id", "My Plugin"), with("version", "latest"),
                with("version", "1.99999999999"), with("minecraft", "26.x"), with("jello_min", "soon"), with("plugin_api", 0), with("sha256", "zz"),
                with("size", 0), with("size", StoreListing.MAX_SIZE + 1), with("title", "\u00a7cRed"), with("summary", "two\nlines"),
                with("page", "http://example.com"), with("page", "javascript:alert(1)")).listings().isEmpty());
        assertEquals(1, parse(entry(), entry()).listings().size(), "the same entry twice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../evil.jar", "..\\evil.jar", "a/b.jar", "a\\b.jar", "C:evil.jar", "C:\\evil.jar", "/etc/evil.jar", "..jar", "a..jar", ".hidden.jar",
            "evil.exe", "evil.jar.exe", "evil.JAR", "evil.jar ", "con.jar", "NUL.jar", "com1.x.jar", "evil.jar:stream.jar", "e\u0000vil.jar", "jello.jar",
            "Jello.jar", "fabric-api-1.0.jar", "evil%2f.jar", ".jar", ""})
    void aFileNameThatCouldLeaveTheFolderOrIsSomebodyElsesIsRefused(String name) {
        assertFalse(StoreListing.safeJar(name));
    }

    @Test
    void ordinaryFileNamesAreFine() {
        for (String name : List.of("jello-seedcracker-1.0.0.jar", "mod_a+mc26.4.jar", "console.jar", "Mod(1).jar")) {
            assertTrue(StoreListing.safeJar(name), name);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "https://github.com/a/b/releases/download/v1/x.jar, true",
            "https://cdn.modrinth.com/data/AANobbMI/versions/Q5/x%2B1.jar, true",
            "http://github.com/a/b/releases/download/v1/x.jar, false",
            "https://github.com.evil.com/a/b/releases/download/v1/x.jar, false",
            "https://evil.com/github.com/a/b/releases/download/v1/x.jar, false",
            "https://github.com@evil.com/a/b/releases/download/v1/x.jar, false",
            "https://user@github.com/a/b/releases/download/v1/x.jar, false",
            "https://github.com:8443/a/b/releases/download/v1/x.jar, false",
            "https://github.com/a/b/raw/main/x.jar, false",
            "https://github.com/a/b/releases/download/../../x.jar, false",
            "https://github.com/a/b/releases/download/%2e%2e/x.jar, false",
            "https://cdn.modrinth.com/data/x.jar?next=evil, false",
            "https://cdn.modrinth.com/other/x.jar, false",
            "file:///C:/x.jar, false"})
    void onlyModrinthAndGithubReleasesOverHttps(String url, boolean ok) {
        assertEquals(ok, StoreListing.allowedUrl(url));
    }

    @Test
    void theNewestThatRunsHereIsPicked() {
        JsonObject later = with("version", "1.10.0");
        later.addProperty("plugin_api", 99);
        JsonObject old = with("minecraft", "26.3");
        old.addProperty("version", "3.0.0");
        StoreCatalogue list = parse(entry(), later, with("version", "1.9.0"), old);
        assertEquals("1.9.0", list.pick("my-plugin", "26.4.1", l -> l.pluginApi() > 2 || !l.minecraft().equals("26.4.1") ? "no" : null).version());
        assertEquals("1.10.0", list.pick("my-plugin", "26.4.1", l -> "no").version(), "nothing runs: the newest for this Minecraft version");
        assertEquals("3.0.0", list.pick("my-plugin", "26.5", l -> "no").version());
        assertNull(list.pick("other", "26.4.1", l -> null));
    }

    @Test
    void newerComparesNumbers() {
        assertTrue(StoreCatalogue.newer("1.10.0", "1.9.0"));
        assertFalse(StoreCatalogue.newer("1.0.0", "1.0.0"));
        assertTrue(StoreCatalogue.newer("1.0.0", "1.0.0-beta.1"));
        assertFalse(StoreCatalogue.newer("2.0.0", "whatever"));
        assertFalse(StoreCatalogue.newer("2.0.0", ""));
    }

    /** The list that is published: nothing in it is left out, and the launcher's add-on lists name the same files. */
    @Test
    void thePublishedListIsGoodAndAgreesWithTheLaunchers() throws Exception {
        byte[] bytes = Files.readAllBytes(DATA.resolve("plugins.json"));
        StoreCatalogue list = StoreCatalogue.parse(bytes);
        assertNotNull(list);
        int entries = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("plugins").size();
        assertEquals(entries, list.listings().size());
        assertTrue(list.ids().contains("jello-seedcracker"));

        try (Stream<Path> files = Files.list(DATA.resolve("addons"))) {
            for (Path file : (Iterable<Path>) files::iterator) {
                JsonObject addons = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (!addons.has("plugins")) {
                    continue;
                }
                for (JsonElement element : addons.getAsJsonArray("plugins")) {
                    JsonObject o = element.getAsJsonObject();
                    for (StoreListing listing : list.listings()) {
                        if (listing.id().equals(o.get("id").getAsString()) && listing.version().equals(o.get("version").getAsString())
                                && listing.minecraft().equals(addons.get("minecraft").getAsString())) {
                            assertEquals(o.get("file").getAsString(), listing.file());
                            assertEquals(o.get("url").getAsString(), listing.url());
                            assertEquals(o.get("sha256").getAsString(), listing.sha256());
                            assertEquals(o.get("size").getAsLong(), listing.size());
                        }
                    }
                }
            }
        }
    }
}
