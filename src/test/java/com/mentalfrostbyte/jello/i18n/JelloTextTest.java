package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.StringReader;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class JelloTextTest {
    @AfterEach
    void forget() {
        JelloText.reset(null);
    }

    @Test
    void englishIsTheCodesText() {
        JelloText.reset("en");
        assertEquals("Library", JelloText.t("studio.library.title", "Library"));
        assertEquals("3 of 8", JelloText.t("party.count", "{0} of {1}", 3, 8));
    }

    @Test
    void aTranslationIsUsedAndAMissingKeyFallsBackToEnglish() {
        JelloText.reset("de");
        JelloText.useTable(JelloLanguage.GERMAN, Map.of("party.count", "{0} von {1}", "settings.title", "Einstellungen"));
        assertEquals("Einstellungen", JelloText.t("settings.title", "Settings"));
        assertEquals("3 von 8", JelloText.t("party.count", "{0} of {1}", 3, 8));
        assertEquals("Not translated", JelloText.t("settings.other", "Not translated"));
    }

    @Test
    void aTranslationCanMoveItsArguments() {
        JelloText.reset("ja");
        JelloText.useTable(JelloLanguage.JAPANESE, Map.of("party.count", "{1}人中{0}人"));
        assertEquals("8人中3人", JelloText.t("party.count", "{0} of {1}", 3, 8));
    }

    @Test
    void aLanguageWithoutAFileShowsEnglish() {
        JelloText.reset("pl");
        JelloText.useTable(JelloLanguage.POLISH, Map.of());
        assertEquals("Settings", JelloText.t("settings.title", "Settings"));
        assertEquals(0.0F, JelloText.translated(JelloLanguage.POLISH));
    }

    @Test
    void aReviewGoesStaleWhenTheEnglishChanges() {
        JelloText.reset("de");
        JelloText.useTable(JelloLanguage.ENGLISH, Map.of("a", "Play", "b", "Settings", "c", "Close", "d", "Open"));
        JelloText.useReviews(JelloLanguage.GERMAN, Map.of("a", JelloText.englishHash("Play"), "b", JelloText.englishHash("Old settings"),
                "gone", JelloText.englishHash("Gone")));
        // "a" still matches; "b" was checked against older English; "gone" is no longer a key.
        assertEquals(0.25F, JelloText.reviewed(JelloLanguage.GERMAN));
        assertEquals(1.0F, JelloText.reviewed(JelloLanguage.ENGLISH));
        // The launcher's hash, so one review workflow fits both.
        assertEquals("811c9dc5", JelloText.englishHash(""));
    }

    @Test
    void sameAsMinecraftFollowsMinecraftsLanguage() {
        JelloText.reset("");
        // No game in tests: Minecraft counts as English (US).
        assertSame(JelloLanguage.ENGLISH, JelloText.language());
    }

    @Test
    void formatLeavesWhatIsNotAnArgument() {
        assertEquals("it's {x} and {5} and 7", JelloText.format("it's {x} and {5} and {0}", 7));
        assertEquals("{}", JelloText.format("{}", 1));
        assertEquals("plain", JelloText.format("plain"));
    }

    @Test
    void minecraftCodesMapToJellosLanguages() {
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft("en_us"));
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft("en_gb"));
        assertSame(JelloLanguage.GERMAN, JelloLanguage.forMinecraft("de_at"));
        assertSame(JelloLanguage.SPANISH, JelloLanguage.forMinecraft("es_mx"));
        assertSame(JelloLanguage.FRENCH, JelloLanguage.forMinecraft("fr_ca"));
        assertSame(JelloLanguage.PORTUGUESE_BRAZIL, JelloLanguage.forMinecraft("pt_br"));
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft("pt_pt"));
        assertSame(JelloLanguage.POLISH, JelloLanguage.forMinecraft("pl_pl"));
        assertSame(JelloLanguage.RUSSIAN, JelloLanguage.forMinecraft("ru_ru"));
        assertSame(JelloLanguage.CHINESE_SIMPLIFIED, JelloLanguage.forMinecraft("zh_cn"));
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft("zh_tw"));
        assertSame(JelloLanguage.JAPANESE, JelloLanguage.forMinecraft("ja_jp"));
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft("it_it"));
        assertSame(JelloLanguage.ENGLISH, JelloLanguage.forMinecraft(null));
    }

    @Test
    void showKeysDrawsEveryKeyAndOffRestoresTheWords() {
        JelloText.reset("de");
        JelloText.useTable(JelloLanguage.GERMAN, Map.of("party.count", "{0} von {1}", "settings.title", "Einstellungen"));
        int[] told = {0};
        JelloText.addListener(() -> told[0]++);
        JelloText.setShowKeys(true);
        assertEquals("settings.title", JelloText.t("settings.title", "Settings"));
        assertEquals("party.count", JelloText.t("party.count", "{0} of {1}", 3, 8));
        assertEquals("settings.other", JelloText.t("settings.other", "Not translated"));
        JelloText.setShowKeys(false);
        assertEquals("Einstellungen", JelloText.t("settings.title", "Settings"));
        assertEquals("3 von 8", JelloText.t("party.count", "{0} of {1}", 3, 8));
        assertEquals(2, told[0]);
    }

    @Test
    void tagsAreTheLaunchers() {
        assertSame(JelloLanguage.CHINESE_SIMPLIFIED, JelloLanguage.byTag("zh-Hans"));
        assertSame(JelloLanguage.PORTUGUESE_BRAZIL, JelloLanguage.byTag("pt-br"));
        assertNull(JelloLanguage.byTag(""));
        assertNull(JelloLanguage.byTag("it"));
    }

    @Test
    void aFileKeepsOnlyText() {
        Map<String, String> words = JelloText.parse(new StringReader("{\"a\": \"Eins\", \"b\": 2, \"c\": {\"d\": \"x\"}}"));
        assertEquals(Map.of("a", "Eins"), words);
    }
}
