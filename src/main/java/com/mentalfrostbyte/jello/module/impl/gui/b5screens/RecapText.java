package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Death Recap's words and numbers (board 04), apart from the game so tests can check them. */
public final class RecapText {
    /** The minus sign of the board, not a hyphen. */
    static final String MINUS = "−";
    public static final String DOT = " · ";

    private RecapText() {
    }

    /** "1.2 s": how long before the death a hit landed. */
    public static String ago(int ticks) {
        return JelloText.t("b5screens.recap.ago", "{0} s", String.format(Locale.ROOT, "%.1f", Math.max(0, ticks) / 20.0));
    }

    /** "14:22", or "1:02:03" past an hour: how long the life lasted. */
    public static String alive(int ticks) {
        int seconds = Math.max(0, ticks) / 20;
        int hours = seconds / 3600;
        return hours > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** "−4.5": health points lost, one decimal at most. */
    public static String damage(float points) {
        return MINUS + number(points);
    }

    /** "2.9", "7": one decimal, none when it is whole. */
    static String number(double value) {
        double rounded = Math.round(value * 10.0) / 10.0;
        return rounded == Math.rint(rounded) ? Long.toString((long) rounded) : String.format(Locale.ROOT, "%.1f", rounded);
    }

    /** A coordinate with the board's minus sign. */
    static String coordinate(int value) {
        return value < 0 ? MINUS + -(long) value : Integer.toString(value);
    }

    /** "812 · 64 · −1204 · Overworld". */
    public static String place(int x, int y, int z, String dimension) {
        return coordinate(x) + DOT + coordinate(y) + DOT + coordinate(z) + DOT + dimension;
    }

    /** What Copy puts on the clipboard: plain, for a command or a chat message. */
    public static String copied(int x, int y, int z) {
        return x + " " + y + " " + z;
    }

    /** "41%", or a dash with no armour on. */
    public static String percent(@Nullable Integer percent) {
        return percent == null ? "—" : percent + "%";
    }

    /**
     * How much of the armour worn is left, from each piece's durability left (0 to 1), or null with none on.
     */
    public static @Nullable Integer armourLeft(float[] pieces) {
        if (pieces.length == 0) {
            return null;
        }
        double sum = 0.0;
        for (float piece : pieces) {
            sum += Math.max(0.0F, Math.min(1.0F, piece));
        }
        return (int) Math.round(sum / pieces.length * 100.0);
    }

    /**
     * One line of "Last hits": a cause on its own ("Fell 11 blocks"), a projectile and who sent it ("Arrow from
     * Blaze_77"), or who hit you with what ("RiverKite · Netherite Sword · critical").
     */
    public static String hit(@Nullable String who, @Nullable String weapon, @Nullable String projectile, @Nullable String cause,
                             boolean critical) {
        if (cause != null) {
            return cause;
        }
        if (projectile != null) {
            return who == null ? projectile : JelloText.t("b5screens.recap.from", "{0} from {1}", projectile, who);
        }
        StringBuilder line = new StringBuilder(who == null ? JelloText.t("b5screens.recap.unknown", "Something") : who);
        if (weapon != null) {
            line.append(DOT).append(weapon);
        }
        if (critical) {
            line.append(DOT).append(JelloText.t("b5screens.recap.critical", "critical"));
        }
        return line.toString();
    }

    /** "with a Netherite Sword · Sharpness V · from 2.9 blocks"; any part may be missing. */
    public static String killedWith(@Nullable String weapon, @Nullable String enchantment, float distance) {
        StringBuilder line = new StringBuilder();
        if (weapon != null) {
            boolean vowel = !weapon.isEmpty() && "AEIOUaeiou".indexOf(weapon.charAt(0)) >= 0;
            line.append(vowel ? JelloText.t("b5screens.recap.withAn", "with an {0}", weapon)
                    : JelloText.t("b5screens.recap.withA", "with a {0}", weapon));
            if (enchantment != null) {
                line.append(DOT).append(enchantment);
            }
        }
        if (distance >= 0.0F) {
            if (!line.isEmpty()) {
                line.append(DOT);
            }
            line.append(JelloText.t("b5screens.recap.distance", "from {0} blocks", number(distance)));
        }
        return line.toString();
    }
}
