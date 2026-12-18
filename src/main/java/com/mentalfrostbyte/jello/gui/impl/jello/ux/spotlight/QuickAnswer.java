package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Spotlight's quick answers, worked out on this machine: "nether 120 -40" and "overworld 15 -5" (the matching
 * coordinates in the other dimension), "distance 120 -40 300 80", "3 stacks 17" (items), "200 items" (stacks) and plain
 * sums ("2*64+12"). Returns null for anything else, so ordinary searches are never taken over.
 *
 * @param title   the answer, large ("Nether  X 15  Z -5")
 * @param working how it was worked out
 * @param copy    what Return copies
 * @param coords  the place the answer names, or null
 */
public record QuickAnswer(String title, String working, String copy, @Nullable Coords coords) {
    /** A column in one dimension; {@code typedX}/{@code typedZ} are the numbers that were typed. */
    public record Coords(boolean nether, int x, int z, int typedX, int typedZ) {
    }

    private static final String NUMBER = "(-?\\d{1,9})";
    private static final String GAP = "(?:\\s*,\\s*|\\s+)";
    private static final Pattern DIMENSION = Pattern.compile("(nether|overworld)\\s+" + NUMBER + GAP + NUMBER);
    private static final Pattern DISTANCE = Pattern.compile("distance\\s+" + NUMBER + GAP + NUMBER + GAP + NUMBER + GAP + NUMBER);
    private static final Pattern STACKS = Pattern.compile("(\\d{1,7})\\s*stacks?(?:\\s*(?:\\+|and)?\\s*(\\d{1,7}))?");
    private static final Pattern ITEMS = Pattern.compile("(\\d{1,9})\\s*items?");
    private static final Pattern SUM = Pattern.compile("[0-9.+\\-*/x^() ]+");

    public static @Nullable QuickAnswer of(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty() || q.length() > 64) {
            return null;
        }

        Matcher m = DIMENSION.matcher(q);
        if (m.matches()) {
            return dimension(m.group(1).equals("nether"), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        }

        m = DISTANCE.matcher(q);
        if (m.matches()) {
            double dx = Double.parseDouble(m.group(3)) - Double.parseDouble(m.group(1));
            double dz = Double.parseDouble(m.group(4)) - Double.parseDouble(m.group(2));
            String blocks = number(Math.round(Math.hypot(dx, dz) * 10.0) / 10.0);
            return new QuickAnswer(JelloText.t("spotlight.answer.blocks", "{0} blocks", blocks), JelloText.t("spotlight.answer.distanceFrom", "From {0}, {1} to {2}, {3} · flat distance", m.group(1), m.group(2), m.group(3), m.group(4)), blocks, null);
        }

        m = STACKS.matcher(q);
        if (m.matches()) {
            long stacks = Long.parseLong(m.group(1));
            long rest = m.group(2) == null ? 0 : Long.parseLong(m.group(2));
            long total = stacks * 64 + rest;
            return new QuickAnswer(JelloText.t("spotlight.answer.items", "{0} items", total), rest > 0 ? JelloText.t("spotlight.answer.stacksAnd", "{0} stacks of 64 and {1}", stacks, rest) : JelloText.t("spotlight.answer.stacks", "{0} stacks of 64", stacks), Long.toString(total), null);
        }

        m = ITEMS.matcher(q);
        if (m.matches()) {
            long total = Long.parseLong(m.group(1));
            String split = total % 64 > 0 ? JelloText.t("spotlight.answer.splitPlus", "{0} stacks + {1}", total / 64, total % 64) : JelloText.t("spotlight.answer.split", "{0} stacks", total / 64);
            return new QuickAnswer(split, JelloText.t("spotlight.answer.itemsInStacks", "{0} items in stacks of 64", total), split, null);
        }

        return sum(q);
    }

    private static QuickAnswer dimension(boolean nether, int x, int z) {
        int toX = nether ? Math.floorDiv(x, 8) : x * 8;
        int toZ = nether ? Math.floorDiv(z, 8) : z * 8;
        String name = nether ? JelloText.t("spotlight.dim.nether", "Nether") : JelloText.t("spotlight.dim.overworld", "Overworld");
        String from = nether ? JelloText.t("spotlight.dim.overworld", "Overworld") : JelloText.t("spotlight.dim.nether", "Nether");
        String working = JelloText.t("spotlight.answer.dimFrom", "From {0} {1}, {2} · {3}", from, x, z, nether ? JelloText.t("spotlight.answer.divided", "divided by 8") : JelloText.t("spotlight.answer.multiplied", "multiplied by 8"));
        return new QuickAnswer(name + "  X " + toX + "  Z " + toZ, working, toX + " " + toZ, new Coords(nether, toX, toZ, x, z));
    }

    /** A sum with at least one operator between two numbers; null for a lone number or anything that does not parse. */
    private static @Nullable QuickAnswer sum(String q) {
        if (!SUM.matcher(q).matches() || !q.matches(".*[0-9)]\\s*[+\\-*/x^]\\s*[-(.]*[0-9].*")) {
            return null;
        }

        Parser parser = new Parser(q);
        try {
            double value = parser.expression();
            parser.skipSpaces();
            if (parser.at != q.length() || !Double.isFinite(value) || Math.abs(value) > 1.0E15) {
                return null;
            }

            String text = number(value);
            return new QuickAnswer(text, q.replaceAll("\\s+", " "), text, null);
        } catch (IllegalArgumentException notASum) {
            return null;
        }
    }

    static String number(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** Recursive descent: + and -, then * / x, then ^ (right to left), then signs, numbers and brackets. */
    private static final class Parser {
        private final String text;
        private int at;
        private int depth;

        Parser(String text) {
            this.text = text;
        }

        double expression() {
            double value = this.term();
            while (true) {
                if (this.take('+')) {
                    value += this.term();
                } else if (this.take('-')) {
                    value -= this.term();
                } else {
                    return value;
                }
            }
        }

        private double term() {
            double value = this.power();
            while (true) {
                if (this.take('*') || this.take('x')) {
                    value *= this.power();
                } else if (this.take('/')) {
                    value /= this.power();
                } else {
                    return value;
                }
            }
        }

        private double power() {
            double value = this.unary();
            return this.take('^') ? Math.pow(value, this.power()) : value;
        }

        private double unary() {
            if (++this.depth > 64) {
                throw new IllegalArgumentException("too deep");
            }

            try {
                if (this.take('-')) {
                    return -this.unary();
                }

                if (this.take('+')) {
                    return this.unary();
                }

                if (this.take('(')) {
                    double value = this.expression();
                    if (!this.take(')')) {
                        throw new IllegalArgumentException("open bracket");
                    }

                    return value;
                }

                int start = this.at;
                while (this.at < this.text.length() && (Character.isDigit(this.text.charAt(this.at)) || this.text.charAt(this.at) == '.')) {
                    this.at++;
                }

                return Double.parseDouble(this.text.substring(start, this.at));
            } finally {
                this.depth--;
            }
        }

        void skipSpaces() {
            while (this.at < this.text.length() && this.text.charAt(this.at) == ' ') {
                this.at++;
            }
        }

        private boolean take(char c) {
            this.skipSpaces();
            if (this.at < this.text.length() && this.text.charAt(this.at) == c) {
                this.at++;
                return true;
            }

            return false;
        }
    }
}
