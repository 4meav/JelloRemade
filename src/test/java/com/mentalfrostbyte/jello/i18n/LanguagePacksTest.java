package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mentalfrostbyte.jello.data.JelloData;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LanguagePacksTest {
    private static final String GERMAN = "{\"settings.title\":\"Einstellungen\"}";

    @AfterEach
    void forget() {
        JelloData.useForTests(null, null, null, null);
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, null);
        LanguagePacks.useClasspath(JelloLanguage.FRENCH, null);
        JelloText.reset(null);
    }

    private static JelloData.Index german(String appMin) throws Exception {
        byte[] b = GERMAN.getBytes(StandardCharsets.UTF_8);
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        return JelloData.parseIndex("{\"schema\":\"jello-data/1\",\"revision\":3,\"parts\":[{\"kind\":\"lang\",\"app\":\"client\",\"tag\":\"de\",\"app_min\":\""
                + appMin + "\",\"done\":100,\"file\":\"lang-client-de.r3.json\",\"sha256\":\"" + sha + "\",\"size\":" + b.length + "},"
                + "{\"kind\":\"lang\",\"app\":\"launcher\",\"tag\":\"fr\",\"file\":\"lang-launcher-fr.r3.json\",\"sha256\":\"" + sha + "\",\"size\":" + b.length + "}]}");
    }

    @Test
    void aDownloadedPackIsUsedAndMissingKeysStayEnglish(@TempDir Path dir) throws Exception {
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, false);
        JelloData.useForTests(dir, german("6.0.0-beta.6"), "6.0.0-beta.6", "26.4.1");
        Files.writeString(dir.resolve("lang-client-de.r3.json"), GERMAN);
        JelloText.reset("de");
        assertEquals("Einstellungen", JelloText.t("settings.title", "Settings"));
        assertEquals("Library", JelloText.t("studio.library.title", "Library"));
        assertEquals(LanguagePacks.Kind.DOWNLOADED, LanguagePacks.status(JelloLanguage.GERMAN).kind());
    }

    @Test
    void withoutItsPackALanguageIsEnglishAndShowsItsSize(@TempDir Path dir) throws Exception {
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, false);
        JelloData.useForTests(dir, german("6.0.0-beta.6"), "6.0.0-beta.6", "26.4.1");
        JelloText.reset("en");
        assertEquals("Settings", JelloText.t("settings.title", "Settings"));
        LanguagePacks.Status status = LanguagePacks.status(JelloLanguage.GERMAN);
        assertEquals(LanguagePacks.Kind.AVAILABLE, status.kind());
        assertEquals(GERMAN.length(), status.size());
        LanguagePacks.useClasspath(JelloLanguage.FRENCH, false);
        assertEquals(LanguagePacks.Kind.NONE, LanguagePacks.status(JelloLanguage.FRENCH).kind(), "the launcher's French pack is not the client's");
    }

    @Test
    void aPackForANewerClientIsNotUsed(@TempDir Path dir) throws Exception {
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, false);
        JelloData.useForTests(dir, german("6.0.0-beta.7"), "6.0.0-beta.6", "26.4.1");
        Files.writeString(dir.resolve("lang-client-de.r3.json"), GERMAN);
        assertNull(LanguagePacks.part(JelloLanguage.GERMAN));
        assertNull(LanguagePacks.cachedWords(JelloLanguage.GERMAN));
        assertEquals(LanguagePacks.Kind.NONE, LanguagePacks.status(JelloLanguage.GERMAN).kind());
    }

    @Test
    void noDataYetIsUnknownAndEnglishIsBuiltIn() {
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, false);
        assertEquals(LanguagePacks.Kind.UNKNOWN, LanguagePacks.status(JelloLanguage.GERMAN).kind());
        assertEquals(LanguagePacks.Kind.BUILT_IN, LanguagePacks.status(JelloLanguage.ENGLISH).kind());
    }

    @Test
    void aPackThatArrivesLaterIsReadAgain(@TempDir Path dir) throws Exception {
        LanguagePacks.useClasspath(JelloLanguage.GERMAN, false);
        JelloData.useForTests(dir, german("6.0.0-beta.6"), "6.0.0-beta.6", "26.4.1");
        JelloText.reset("de");
        assertEquals("Settings", JelloText.t("settings.title", "Settings"));
        Files.writeString(dir.resolve("lang-client-de.r3.json"), GERMAN);
        JelloText.dataChanged();
        assertEquals("Einstellungen", JelloText.t("settings.title", "Settings"));
    }
}
