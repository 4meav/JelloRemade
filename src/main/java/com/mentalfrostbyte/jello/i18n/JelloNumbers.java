package com.mentalfrostbyte.jello.i18n;

import java.text.DecimalFormatSymbols;
import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAccessor;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Numbers and short dates as Jello's language writes them: "0.16" and "1,204" in English, "0,16" and "1.204" in German.
 * Coordinates keep their own form (no grouping), so they're not formatted here.
 */
public final class JelloNumbers {
    /** A real minus sign, as Jello's screens write negatives. */
    public static final String MINUS = "−";
    private static final char NARROW_NO_BREAK_SPACE = ' ';
    private static final Map<JelloLanguage, Character> GROUPING = new EnumMap<>(JelloLanguage.class);
    private static final Map<JelloLanguage, DateTimeFormatter> DAY = new EnumMap<>(JelloLanguage.class);

    static {
        for (JelloLanguage language : JelloLanguage.values()) {
            char grouping = DecimalFormatSymbols.getInstance(locale(language)).getGroupingSeparator();
            // French, Polish and Russian group with a space that never breaks the number: always the narrow one.
            GROUPING.put(language, Character.isSpaceChar(grouping) ? NARROW_NO_BREAK_SPACE : grouping);
            DAY.put(language, language == JelloLanguage.ENGLISH ? DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
                    : DateTimeFormatter.ofLocalizedPattern("MMMd").withLocale(locale(language)));
        }
    }

    private JelloNumbers() {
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

    /** A short weekday in Jello's language: "Mon", "Mo.", "月". */
    public static String weekday(DayOfWeek day) {
        return weekday(day, JelloText.language());
    }

    static String weekday(DayOfWeek day, JelloLanguage language) {
        return day.getDisplayName(TextStyle.SHORT, language == JelloLanguage.ENGLISH ? Locale.ENGLISH : locale(language));
    }
}
