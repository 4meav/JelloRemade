package com.mentalfrostbyte.jello.i18n;

import java.util.Locale;

/** Numbers as Jello's language writes them: "0.16" in English, "0,16" in German. Coordinates keep their own form. */
public final class JelloNumbers {
    private JelloNumbers() {
    }

    /** Jello's language as a {@link Locale}, for numbers. */
    public static Locale locale() {
        return Locale.forLanguageTag(JelloText.language().tag());
    }

    /** {@code value} with {@code digits} decimals in Jello's language: "0.16" in English, "0,16" in German. */
    public static String decimal(double value, int digits) {
        return decimal(value, digits, locale());
    }

    static String decimal(double value, int digits, Locale locale) {
        return String.format(locale, "%." + digits + "f", value);
    }
}
