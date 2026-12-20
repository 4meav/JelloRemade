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

    @Test
    void datesWithAYearInTheLanguage() {
        LocalDate day = LocalDate.of(2026, 12, 18);
        assertEquals("18 Dec 2026", JelloNumbers.date(day, JelloLanguage.ENGLISH));
        assertEquals("18. Dez. 2026", JelloNumbers.date(day, JelloLanguage.GERMAN));
        assertEquals("18 dic 2026", JelloNumbers.date(day, JelloLanguage.SPANISH));
        assertEquals("18 déc. 2026", JelloNumbers.date(day, JelloLanguage.FRENCH));
        assertEquals("18 de dez. de 2026", JelloNumbers.date(day, JelloLanguage.PORTUGUESE_BRAZIL));
        assertEquals("18 gru 2026", JelloNumbers.date(day, JelloLanguage.POLISH));
        assertEquals("18 дек. 2026", JelloNumbers.date(day, JelloLanguage.RUSSIAN));
        assertEquals("2026年12月18日", JelloNumbers.date(day, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("2026年12月18日", JelloNumbers.date(day, JelloLanguage.JAPANESE));
        assertEquals("December 2026", JelloNumbers.month(day, JelloLanguage.ENGLISH));
        assertEquals("Dezember 2026", JelloNumbers.month(day, JelloLanguage.GERMAN));
        assertEquals("diciembre de 2026", JelloNumbers.month(day, JelloLanguage.SPANISH));
        assertEquals("décembre 2026", JelloNumbers.month(day, JelloLanguage.FRENCH));
        assertEquals("dezembro de 2026", JelloNumbers.month(day, JelloLanguage.PORTUGUESE_BRAZIL));
        assertEquals("grudzień 2026", JelloNumbers.month(day, JelloLanguage.POLISH));
        assertEquals("декабря 2026", JelloNumbers.month(day, JelloLanguage.RUSSIAN));
        assertEquals("2026年12月", JelloNumbers.month(day, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("2026年12月", JelloNumbers.month(day, JelloLanguage.JAPANESE));
        assertEquals("18 December 2026", JelloNumbers.longDate(day, JelloLanguage.ENGLISH));
        assertEquals("18. Dezember 2026", JelloNumbers.longDate(day, JelloLanguage.GERMAN));
        assertEquals("18 de diciembre de 2026", JelloNumbers.longDate(day, JelloLanguage.SPANISH));
        assertEquals("18 décembre 2026", JelloNumbers.longDate(day, JelloLanguage.FRENCH));
        assertEquals("18 de dezembro de 2026", JelloNumbers.longDate(day, JelloLanguage.PORTUGUESE_BRAZIL));
        assertEquals("18 grudnia 2026", JelloNumbers.longDate(day, JelloLanguage.POLISH));
        assertEquals("18 декабря 2026", JelloNumbers.longDate(day, JelloLanguage.RUSSIAN));
        assertEquals("2026年12月18日", JelloNumbers.longDate(day, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("2026年12月18日", JelloNumbers.longDate(day, JelloLanguage.JAPANESE));
    }

    @Test
    void aDayOfThisYearIsAHeading() {
        LocalDate day = LocalDate.of(2026, 12, 18);
        assertEquals("Friday 18 December", JelloNumbers.weekdayDate(day, JelloLanguage.ENGLISH));
        assertEquals("Freitag, 18. Dezember", JelloNumbers.weekdayDate(day, JelloLanguage.GERMAN));
        assertEquals("Viernes, 18 de diciembre", JelloNumbers.weekdayDate(day, JelloLanguage.SPANISH));
        assertEquals("Vendredi 18 décembre", JelloNumbers.weekdayDate(day, JelloLanguage.FRENCH));
        assertEquals("Sexta-feira, 18 de dezembro", JelloNumbers.weekdayDate(day, JelloLanguage.PORTUGUESE_BRAZIL));
        assertEquals("Piątek, 18 grudnia", JelloNumbers.weekdayDate(day, JelloLanguage.POLISH));
        assertEquals("Пятница, 18 декабря", JelloNumbers.weekdayDate(day, JelloLanguage.RUSSIAN));
        assertEquals("12月18日星期五", JelloNumbers.weekdayDate(day, JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals("12月18日金曜日", JelloNumbers.weekdayDate(day, JelloLanguage.JAPANESE));
    }

    /** Sentences end with the date ("Rules checked {0}."), so it never brings its own full stop. */
    @Test
    void aDateWithAYearNeverEndsInAFullStop() {
        for (JelloLanguage language : JelloLanguage.values()) {
            for (int month = 1; month <= 12; month++) {
                String text = JelloNumbers.date(LocalDate.of(2026, month, 3), language);
                assertEquals(false, text.endsWith("."), language.tag() + ": " + text);
            }
        }
    }
}
