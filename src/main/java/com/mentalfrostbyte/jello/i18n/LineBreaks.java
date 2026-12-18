package com.mentalfrostbyte.jello.i18n;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a line may break, for the client's word-wrapping helpers (beta 5 translations). They wrap by
 * {@code text.split(" ")} and {@code line + " " + word}; Chinese and Japanese have no spaces, so a whole sentence was one
 * "word" and was cut. The helpers use {@link #words} and {@link #join} instead:
 * <ul>
 *   <li>Text without Chinese or Japanese: {@code split(" ")} and {@code line + " " + word}, so every English and
 *   European layout stays as it was (only a double space now wraps as one).</li>
 *   <li>Text with them: a break is allowed at spaces and between two CJK characters, except before closing
 *   punctuation, small kana and the long vowel mark (、。」ー っ …) and after opening punctuation (「（ …), the basic
 *   Japanese and Chinese line-start and line-end rules. A space in the text stays at the end of the unit before it, so
 *   {@link #join} puts it back.</li>
 * </ul>
 */
public final class LineBreaks {
    /** Never at the start of a line. */
    private static final String NO_START = "、。，．,.:;?!！？：；・）」』】〕〉》〙〗｝］〟’”%％‐–—…ーゝゞぁぃぅぇぉっゃゅょゎゕゖァィゥェォッャュョヮヵヶㇰㇱㇲㇳㇴㇵㇶㇷㇸㇹㇺㇻㇼㇽㇾㇿ々〻";
    /** Never at the end of a line. */
    private static final String NO_END = "（「『【〔〈《〘〖｛［〝‘“";

    private LineBreaks() {
    }

    /** The units a line may break between: {@code text.split(" ")} for text without CJK. */
    public static String[] words(String text) {
        if (!hasCjk(text)) {
            return text.split(" ");
        }
        List<String> units = new ArrayList<>();
        StringBuilder unit = new StringBuilder();
        int previous = -1;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == ' ') {
                unit.append(' ');
                previous = cp;
                continue;
            }
            boolean breakBefore = unit.length() > 0 && (previous == ' ' || breaksBetween(previous, cp));
            if (breakBefore) {
                units.add(unit.toString());
                unit.setLength(0);
            }
            unit.appendCodePoint(cp);
            previous = cp;
        }
        if (unit.length() > 0) {
            units.add(unit.toString());
        }
        return units.toArray(String[]::new);
    }

    /**
     * True when a line may break between two characters with no space between them: next to a CJK character, unless
     * {@code next} may not start a line or {@code previous} may not end one. For wrappers that split text themselves.
     */
    public static boolean breaksBetween(int previous, int next) {
        return (isCjk(next) || isCjk(previous)) && NO_START.indexOf(next) < 0 && NO_END.indexOf(previous) < 0;
    }

    /** {@code line} with {@code word} after it: {@code line + " " + word}, without the space where CJK text has none. */
    public static String join(CharSequence lineSoFar, String word) {
        String line = lineSoFar.toString();
        if (line.isEmpty()) {
            return word;
        }
        if (line.endsWith(" ")) {
            // A unit of CJK text keeps the space that followed it.
            return line + word;
        }
        if (!hasCjk(line) && !hasCjk(word)) {
            return line + " " + word;
        }
        return line + (needsSpace(line, word) ? " " : "") + word;
    }

    /** Between two units of CJK text: a space only where neither side is CJK (two Latin words). */
    private static boolean needsSpace(String line, String word) {
        int last = line.codePointBefore(line.length());
        int first = word.isEmpty() ? ' ' : word.codePointAt(0);
        return !isCjk(last) && !isCjk(first) && NO_START.indexOf(first) < 0;
    }

    /** True when {@code text} has a Chinese or Japanese character. */
    public static boolean hasCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isCjk(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Han, kana, CJK punctuation and full-width forms. */
    static boolean isCjk(int cp) {
        return cp >= 0x3000 && cp <= 0x30FF // CJK punctuation, hiragana, katakana
                || cp >= 0x3400 && cp <= 0x4DBF // Han extension A
                || cp >= 0x4E00 && cp <= 0x9FFF // Han
                || cp >= 0xF900 && cp <= 0xFAFF // compatibility ideographs
                || cp >= 0xFF00 && cp <= 0xFFEF // full-width forms
                || cp >= 0x31F0 && cp <= 0x31FF // katakana extension
                || cp >= 0x20000 && cp <= 0x3FFFF; // Han extensions B and later
    }
}
