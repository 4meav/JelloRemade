package com.mentalfrostbyte.jello.i18n;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Decimals in each of Jello's languages: a comma where the language writes one, never digit grouping. */
class JelloNumbersTest {
    private static String in(JelloLanguage language, double value, int digits) {
        return JelloNumbers.decimal(value, digits, Locale.forLanguageTag(language.tag()));
    }

    @Test
    void decimalsUseTheLanguagesMark() {
        assertEquals("0.16", in(JelloLanguage.ENGLISH, 0.16, 2));
        assertEquals("0,16", in(JelloLanguage.GERMAN, 0.16, 2));
        assertEquals("0,2", in(JelloLanguage.FRENCH, 0.2, 1));
        assertEquals("1,5", in(JelloLanguage.SPANISH, 1.5, 1));
        assertEquals("1,5", in(JelloLanguage.PORTUGUESE_BRAZIL, 1.5, 1));
        assertEquals("1,5", in(JelloLanguage.POLISH, 1.5, 1));
        assertEquals("1,5", in(JelloLanguage.RUSSIAN, 1.5, 1));
        assertEquals("1.5", in(JelloLanguage.JAPANESE, 1.5, 1));
        assertEquals("1.5", in(JelloLanguage.CHINESE_SIMPLIFIED, 1.5, 1));
    }

    @Test
    void noGroupingAndPlainDigits() {
        for (JelloLanguage language : JelloLanguage.values()) {
            String text = in(language, 12345.678, 1);
            assertEquals("12345", text.substring(0, 5), language.tag());
            assertEquals("7", text.substring(6), language.tag());
        }
    }
}
