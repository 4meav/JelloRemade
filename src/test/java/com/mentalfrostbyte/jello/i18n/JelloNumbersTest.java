package com.mentalfrostbyte.jello.i18n;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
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

    @Test
    void countsGroupAsTheLanguageWrites() {
        assertEquals("1,204", JelloNumbers.count(1204, JelloLanguage.ENGLISH));
        assertEquals("1.204", JelloNumbers.count(1204, JelloLanguage.GERMAN));
        assertEquals("1\u202F204", JelloNumbers.count(1204, JelloLanguage.FRENCH));
        assertEquals("1\u202F204", JelloNumbers.count(1204, JelloLanguage.POLISH));
        assertEquals("1\u202F204", JelloNumbers.count(1204, JelloLanguage.RUSSIAN));
        assertEquals("1,204", JelloNumbers.count(1204, JelloLanguage.JAPANESE));
        assertEquals("1,204", JelloNumbers.count(1204, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("1.234.567", JelloNumbers.count(1234567, JelloLanguage.GERMAN));
        assertEquals("−1.204", JelloNumbers.count(-1204, JelloLanguage.GERMAN));
        assertEquals("58", JelloNumbers.count(58, JelloLanguage.GERMAN));
    }

    @Test
    void shortDatesInTheLanguage() {
        LocalDate day = LocalDate.of(2026, 12, 18);
        assertEquals("18 Dec", JelloNumbers.dayMonth(day, JelloLanguage.ENGLISH));
        assertEquals("18. Dez.", JelloNumbers.dayMonth(day, JelloLanguage.GERMAN));
        assertEquals("12月18日", JelloNumbers.dayMonth(day, JelloLanguage.JAPANESE));
        assertEquals("12月18日", JelloNumbers.dayMonth(day, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("Mon", JelloNumbers.weekday(DayOfWeek.MONDAY, JelloLanguage.ENGLISH));
        assertEquals("Mo.", JelloNumbers.weekday(DayOfWeek.MONDAY, JelloLanguage.GERMAN));
        for (JelloLanguage language : JelloLanguage.values()) {
            String text = JelloNumbers.dayMonth(day, language);
            assertEquals(true, text.contains("18"), language.tag() + ": " + text);
            if (language != JelloLanguage.ENGLISH) {
                assertEquals(false, text.contains("Dec"), language.tag() + ": " + text);
            }
        }
    }
}
