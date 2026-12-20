package com.mentalfrostbyte.jello.i18n;

import java.text.DecimalFormatSymbols;
import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAccessor;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Numbers and dates as Jello's language writes them: "0.16" and "1,204" in English, "0,16" and "1.204" in German.
 * Coordinates keep their own form (no grouping), so they're not formatted here.
 */
public final class JelloNumbers {
    /** A real minus sign, as Jello's screens write negatives. */
    public static final String MINUS = "−";
    private static final char NARROW_NO_BREAK_SPACE = ' ';
    private static final Map<JelloLanguage, Character> GROUPING = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> DAY = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> DATE = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> MONTH = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> LONG_DATE = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> WEEKDAY_DATE = new EnumMap<>(JelloLanguage.class);

    static {
        for (JelloLanguage language : JelloLanguage.values()) {
            char grouping = DecimalFormatSymbols.getInstance(locale(language)).getGroupingSeparator();
            // French, Polish and Russian group with a space that never breaks the number: always the narrow one.
            GROUPING.put(language, Character.isSpaceChar(grouping) ? NARROW_NO_BREAK_SPACE : grouping);
            DAY.put(language, language == JelloLanguage.ENGLISH ? DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
                    : DateTimeFormatter.ofLocalizedPattern("MMMd").withLocale(locale(language)));
            // Russian: without the "г." Java adds after the year (a sentence may end there), and the month as in "с декабря".
            DATE.put(language, switch (language) {
                case ENGLISH, RUSSIAN -> pattern("d MMM yyyy", language);
                default -> DateTimeFormatter.ofLocalizedPattern("yMMMd").withLocale(locale(language));
            });
            MONTH.put(language, switch (language) {
                case ENGLISH, RUSSIAN -> pattern("MMMM yyyy", language);
                default -> DateTimeFormatter.ofLocalizedPattern("yMMMM").withLocale(locale(language));
            });
            LONG_DATE.put(language, switch (language) {
                case ENGLISH, RUSSIAN -> pattern("d MMMM yyyy", language);
                default -> DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale(language));
            });
            // Java has no full weekday and month without the year for every language: it shortens them in French and Russian.
            WEEKDAY_DATE.put(language, pattern(switch (language) {
                case ENGLISH, FRENCH -> "EEEE d MMMM";
                case GERMAN -> "EEEE, d. MMMM";
                case SPANISH, PORTUGUESE_BRAZIL -> "EEEE, d 'de' MMMM";
                case POLISH, RUSSIAN -> "EEEE, d MMMM";
                case CHINESE_SIMPLIFIED, JAPANESE -> "M月d日EEEE";
            }, language));
        }
    }

    private JelloNumbers() {
    }

    private static DateTimeFormatter pattern(String pattern, JelloLanguage language) {
        return DateTimeFormatter.ofPattern(pattern, language == JelloLanguage.ENGLISH ? Locale.ENGLISH : locale(language));
    }

    /** Jello's language as a {@link Locale}, for numbers. */
    public static Locale locale() {
        return locale(JelloText.language());
    }

    static Locale locale(JelloLanguage language) {
        return Locale.forLanguageTag(language.tag());
    }

    /** {@code value} with {@code digits} decimals in Jello's language: "0.16" in English, "0,16" in German. */
    public static String decimal(double value, int digits) {
        return decimal(value, digits, locale());
    }

    static String decimal(double value, int digits, Locale locale) {
        return String.format(locale, "%." + digits + "f", value);
    }

    /**
     * A count or amount grouped as Jello's language writes it, with a real minus: "1,204" in English, Japanese and
     * Chinese, "1.204" in German, "1 204" with a narrow no-break space in French, Polish and Russian.
     */
    public static String count(long n) {
        return count(n, JelloText.language());
    }

    static String count(long n, JelloLanguage language) {
        String digits = String.format(Locale.ROOT, "%,d", Math.abs(n)).replace(',', GROUPING.get(language));
        return n < 0 ? MINUS + digits : digits;
    }

    /** A day and short month in Jello's language: "18 Dec", "18. Dez.", "12月18日". */
    public static String dayMonth(TemporalAccessor date) {
        return dayMonth(date, JelloText.language());
    }

    static String dayMonth(TemporalAccessor date, JelloLanguage language) {
        return DAY.get(language).format(date);
    }

    /** A short date in Jello's language: "18 Dec 2026", "18. Dez. 2026", "2026年12月18日". */
    public static String date(TemporalAccessor date) {
        return date(date, JelloText.language());
    }

    static String date(TemporalAccessor date, JelloLanguage language) {
        return DATE.get(language).format(date);
    }

    /** A month and year in Jello's language: "December 2026", "Dezember 2026", "2026年12月". */
    public static String month(TemporalAccessor date) {
        return month(date, JelloText.language());
    }

    static String month(TemporalAccessor date, JelloLanguage language) {
        return MONTH.get(language).format(date);
    }

    /** A date in full, as a heading, in Jello's language: "18 December 2026", "18. Dezember 2026". */
    public static String longDate(TemporalAccessor date) {
        return longDate(date, JelloText.language());
    }

    static String longDate(TemporalAccessor date, JelloLanguage language) {
        return LONG_DATE.get(language).format(date);
    }

    /** A day of this year, as a heading, in Jello's language: "Friday 18 December", "Freitag, 18. Dezember". */
    public static String weekdayDate(TemporalAccessor date) {
        return weekdayDate(date, JelloText.language());
    }

    static String weekdayDate(TemporalAccessor date, JelloLanguage language) {
        String text = WEEKDAY_DATE.get(language).format(date);
        return text.substring(0, 1).toUpperCase(locale(language)) + text.substring(1);
    }

    /** A short weekday in Jello's language: "Mon", "Mo.", "月". */
    public static String weekday(DayOfWeek day) {
        return weekday(day, JelloText.language());
    }

    static String weekday(DayOfWeek day, JelloLanguage language) {
        return day.getDisplayName(TextStyle.SHORT, language == JelloLanguage.ENGLISH ? Locale.ENGLISH : locale(language));
    }
}
