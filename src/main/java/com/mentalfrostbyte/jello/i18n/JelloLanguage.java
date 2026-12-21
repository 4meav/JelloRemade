package com.mentalfrostbyte.jello.i18n;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The languages Jello's own text can be in: the launcher's list (beta 5), in the order Jello Settings shows them. Tags
 * are the launcher's ({@code en}, {@code de}, {@code pt-BR}, {@code zh-Hans}, ...) and name the files in
 * {@code assets/sigma/i18n/<tag>.json}.
 *
 * <p>Fonts: the light face covers Latin, Latin Extended-A and most of Cyrillic; the medium face
 * ({@code helvetica-neue-medium.ttf}) has only Basic Latin and Latin-1; there is no CJK face. Letters a face lacks draw
 * glyph by glyph in {@link FallbackFonts}: the system font closest to Helvetica Neue for that script and weight, or
 * Minecraft's own unifont when the system has none.
 */
public enum JelloLanguage {
    ENGLISH("en", "English", "English"),
    GERMAN("de", "Deutsch", "German"),
    SPANISH("es", "Español", "Spanish"),
    FRENCH("fr", "Français", "French"),
    PORTUGUESE_BRAZIL("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
    POLISH("pl", "Polski", "Polish"),
    RUSSIAN("ru", "Русский", "Russian"),
    CHINESE_SIMPLIFIED("zh-Hans", "简体中文", "Chinese (Simplified)"),
    JAPANESE("ja", "日本語", "Japanese");

    /** {@code values()} once (it copies the array every call). */
    private static final JelloLanguage[] VALUES = values();

    private final String tag;
    private final String nativeName;
    private final String englishName;

    JelloLanguage(String tag, String nativeName, String englishName) {
        this.tag = tag;
        this.nativeName = nativeName;
        this.englishName = englishName;
    }

    /** The launcher's tag, also the language file's name. */
    public String tag() {
        return this.tag;
    }

    /** The language's name in its own words ("Deutsch"): never translated. */
    public String nativeName() {
        return this.nativeName;
    }

    /** The language's name in the player's language ("German" in English). Literal keys, so en.json lists them. */
    public String displayName() {
        return switch (this) {
            case ENGLISH -> JelloText.t("language.en", "English");
            case GERMAN -> JelloText.t("language.de", "German");
            case SPANISH -> JelloText.t("language.es", "Spanish");
            case FRENCH -> JelloText.t("language.fr", "French");
            case PORTUGUESE_BRAZIL -> JelloText.t("language.pt-BR", "Portuguese (Brazil)");
            case POLISH -> JelloText.t("language.pl", "Polish");
            case RUSSIAN -> JelloText.t("language.ru", "Russian");
            case CHINESE_SIMPLIFIED -> JelloText.t("language.zh-Hans", "Chinese (Simplified)");
            case JAPANESE -> JelloText.t("language.ja", "Japanese");
        };
    }

    /** The language's English name. */
    public String englishName() {
        return this.englishName;
    }

    /** The language with {@code tag} (any case), or null. */
    public static @Nullable JelloLanguage byTag(@Nullable String tag) {
        if (tag == null || tag.isEmpty()) {
            return null;
        }
        for (JelloLanguage language : VALUES) {
            if (language.tag.equalsIgnoreCase(tag)) {
                return language;
            }
        }
        return null;
    }

    /**
     * The language Jello shows for Minecraft's language code ({@code de_de}, {@code pt_br}, {@code zh_cn}): the one with
     * the same language, English when Jello has none. Portuguese from Portugal and traditional Chinese stay English
     * (Brazilian Portuguese and simplified Chinese are not safe stand-ins).
     */
    public static JelloLanguage forMinecraft(@Nullable String code) {
        if (code == null || code.isEmpty()) {
            return ENGLISH;
        }
        // Asked for by every text, every frame: the answer for the last code is kept.
        Mapped last = lastMapped;
        if (last != null && last.code.equals(code)) {
            return last.language;
        }
        JelloLanguage language = map(code);
        lastMapped = new Mapped(code, language);
        return language;
    }

    private record Mapped(String code, JelloLanguage language) {
    }

    private static volatile @Nullable Mapped lastMapped;

    private static JelloLanguage map(String code) {
        String lower = code.toLowerCase(Locale.ROOT);
        int cut = lower.indexOf('_');
        String language = cut < 0 ? lower : lower.substring(0, cut);
        String region = cut < 0 ? "" : lower.substring(cut + 1);
        return switch (language) {
            case "de" -> GERMAN;
            case "es" -> SPANISH;
            case "fr" -> FRENCH;
            case "pt" -> region.equals("br") ? PORTUGUESE_BRAZIL : ENGLISH;
            case "pl" -> POLISH;
            case "ru" -> RUSSIAN;
            case "zh" -> region.equals("cn") || region.equals("sg") ? CHINESE_SIMPLIFIED : ENGLISH;
            case "ja" -> JAPANESE;
            default -> ENGLISH;
        };
    }
}
