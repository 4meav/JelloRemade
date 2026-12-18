package com.mentalfrostbyte.jello.i18n;

import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * The fonts for letters Jello's own faces lack (beta 5): Polish and Cyrillic letters missing from Helvetica Neue
 * Medium, Chinese and Japanese, symbols. Both text renderers ask here per code point the face cannot draw: the Slick
 * fonts' distance-field glyphs ({@code DistanceFieldFont}) and UI 6's {@code Ui6Font}.
 *
 * <p>The order:
 * <ol>
 *   <li>The font Jello downloaded for the language in use ({@link LanguageFonts}): Inter for Polish and Russian, Noto
 *   Sans SC for Chinese, Noto Sans JP for Japanese, at the weight of the Jello face. Not there yet, or offline: the
 *   system fonts below.</li>
 *   <li>The system font closest to Helvetica Neue in each script, at the weight closest to the Jello face (stem
 *   thickness measured at 200 px: the light face's 13 px, the regular's 18, the medium's 22):
 *   <ul>
 *     <li>Windows: Segoe UI (Semilight, Regular, Semibold) for Latin, Cyrillic and Greek; Yu Gothic UI for Japanese and
 *     Microsoft YaHei UI for Chinese.</li>
 *     <li>macOS: Helvetica Neue; Hiragino Sans; PingFang SC.</li>
 *     <li>Linux: Noto Sans CJK, then DejaVu Sans, when installed.</li>
 *   </ul>
 *   Japanese text tries the Japanese font first, every other language the Chinese one first: the same Han character
 *   is drawn in the form its language expects, and each covers the other's gaps (Yu Gothic has no simplified-only
 *   characters).</li>
 *   <li>The JDK's composite Dialog font, which falls back across whatever else the system has (Korean, symbols).</li>
 *   <li>None of those: {@link MinecraftGlyphs}, Minecraft's own unifont, so a letter is never a box.</li>
 * </ol>
 *
 * <p>{@link #generation()} changes when the player's language moves Japanese in or out of first place, or brings in another
 * downloaded font, and when that font is ready: glyph caches that hold fallback glyphs drop them then.
 */
public final class FallbackFonts {
    /** A Jello face's weight, by its stem thickness. */
    public enum Weight {
        /** helvetica-neue-light.ttf. */
        LIGHT,
        /** regular.ttf (UI 6's "uiRegular"). */
        REGULAR,
        /** helvetica-neue-medium.ttf. */
        MEDIUM
    }

    private static final String OS = osName();
    /** Chains by weight and Japanese-first, at 1 px. */
    private static final Map<String, List<Font>> CHAINS = new ConcurrentHashMap<>();
    private static final Font DIALOG = new Font(Font.DIALOG, Font.PLAIN, 1);
    private static volatile boolean japaneseFirst;
    /** The downloaded font the language in use needs (null: none), and {@link LanguageFonts#version()} when last seen. */
    private static volatile LanguageFonts.@Nullable Pack pack;
    private static volatile int packsSeen = -1;
    private static volatile int generation;
    private static final long CHECK_NANOS = 250_000_000L;
    private static volatile long checkedAt = System.nanoTime() - CHECK_NANOS;

    private FallbackFonts() {
    }

    /** The weight of a Jello face: medium for Helvetica Neue Medium or a bold style, regular for regular.ttf, else light. */
    public static Weight weightOf(Font face) {
        String name = (face.getFontName() + " " + face.getFamily()).toLowerCase(Locale.ROOT);
        if (face.isBold() || name.contains("medium") || name.contains("bold")) {
            return Weight.MEDIUM;
        }
        return name.contains("light") || name.contains("thin") ? Weight.LIGHT : Weight.REGULAR;
    }

    /** The weight for a CSS weight (UI 6's font tokens: 300, 400, 500). */
    public static Weight weightOf(int cssWeight) {
        return cssWeight >= 500 ? Weight.MEDIUM : cssWeight >= 400 ? Weight.REGULAR : Weight.LIGHT;
    }

    /**
     * The system font, at 1 px, that draws {@code codePoint}: the first in the chain that has it. Null when none does:
     * draw it with {@link MinecraftGlyphs} then.
     */
    public static @Nullable Font forCodePoint(int codePoint, Weight weight) {
        List<Font> chain = chain(weight);
        LanguageFonts.Pack downloaded = pack;
        if (downloaded != null) {
            Font font = LanguageFonts.font(downloaded, weight);
            if (font != null && font.canDisplay(codePoint)) {
                return font;
            }
        }
        for (Font font : chain) {
            if (font.canDisplay(codePoint)) {
                return font;
            }
        }
        return null;
    }

    /**
     * Changes when fallback glyphs drawn before may now come from another font: the player picked another language, or
     * its downloaded font is ready. The language is looked at four times a second at most: glyph lookups ask on every
     * draw. A language that needs a downloaded font asks for it here, once each time it becomes the language in use.
     */
    public static int generation() {
        long now = System.nanoTime();
        if (now - checkedAt < CHECK_NANOS) {
            return generation;
        }
        checkedAt = now;
        JelloLanguage language = JelloText.language();
        boolean japanese = language == JelloLanguage.JAPANESE;
        LanguageFonts.Pack wanted = LanguageFonts.forLanguage(language);
        int packs = LanguageFonts.version();
        if (japanese != japaneseFirst || wanted != pack || packs != packsSeen) {
            synchronized (FallbackFonts.class) {
                if (wanted != pack && wanted != null) {
                    LanguageFonts.request(wanted);
                }
                if (japanese != japaneseFirst || wanted != pack || packs != packsSeen) {
                    japaneseFirst = japanese;
                    pack = wanted;
                    packsSeen = packs;
                    generation++;
                }
            }
        }
        return generation;
    }

    private static List<Font> chain(Weight weight) {
        generation();
        boolean japanese = japaneseFirst;
        return CHAINS.computeIfAbsent(weight + (japanese ? "/ja" : ""), key -> build(weight, japanese));
    }

    private static List<Font> build(Weight weight, boolean japanese) {
        List<String> latin = new ArrayList<>();
        List<String> ja = new ArrayList<>();
        List<String> zh = new ArrayList<>();
        switch (OS) {
            case "windows" -> {
                latin.add(switch (weight) {
                    case LIGHT -> "Segoe UI Semilight";
                    case REGULAR -> "Segoe UI";
                    case MEDIUM -> "Segoe UI Semibold";
                });
                latin.add("Segoe UI");
                ja.add(weight == Weight.MEDIUM ? "Yu Gothic UI Semibold" : "Yu Gothic UI");
                ja.add("Yu Gothic UI");
                zh.add(weight == Weight.LIGHT ? "Microsoft YaHei UI Light" : "Microsoft YaHei UI");
                zh.add("Microsoft YaHei UI");
            }
            case "macos" -> {
                latin.add(switch (weight) {
                    case LIGHT -> "Helvetica Neue Light";
                    case REGULAR -> "Helvetica Neue";
                    case MEDIUM -> "Helvetica Neue Medium";
                });
                latin.add("Helvetica Neue");
                ja.add(switch (weight) {
                    case LIGHT -> "Hiragino Sans W3";
                    case REGULAR -> "Hiragino Sans W4";
                    case MEDIUM -> "Hiragino Sans W6";
                });
                ja.add("Hiragino Sans W3");
                ja.add("Hiragino Kaku Gothic ProN W3");
                zh.add(switch (weight) {
                    case LIGHT -> "PingFang SC Light";
                    case REGULAR -> "PingFang SC Regular";
                    case MEDIUM -> "PingFang SC Medium";
                });
                zh.add("PingFang SC");
            }
            default -> {
                String cjk = weight == Weight.MEDIUM ? " Medium" : weight == Weight.LIGHT ? " Light" : "";
                ja.add("Noto Sans CJK JP" + cjk);
                ja.add("Noto Sans CJK JP");
                zh.add("Noto Sans CJK SC" + cjk);
                zh.add("Noto Sans CJK SC");
                latin.add("DejaVu Sans");
                latin.add("Noto Sans");
            }
        }

        List<String> names = new ArrayList<>(latin);
        names.addAll(japanese ? ja : zh);
        names.addAll(japanese ? zh : ja);
        List<Font> chain = new ArrayList<>();
        for (String name : names) {
            Font font = installed(name);
            if (font != null && !chain.contains(font)) {
                chain.add(font);
            }
        }
        chain.add(DIALOG);
        return List.copyOf(chain);
    }

    /** The system font called {@code name} (family or full name), or null when the system has none: AWT gives Dialog then. */
    private static @Nullable Font installed(String name) {
        Font font = new Font(name, Font.PLAIN, 1);
        String family = font.getFamily(Locale.ROOT);
        return family.equalsIgnoreCase(Font.DIALOG) && !name.equalsIgnoreCase(Font.DIALOG) ? null : font;
    }

    private static String osName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            return "windows";
        }
        return os.startsWith("mac") || os.contains("darwin") ? "macos" : "linux";
    }
}
