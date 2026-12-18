package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

/**
 * Where Player Menu's actions sit on its ring (board 10), apart from the game so tests can check it. Angles are in degrees,
 * as the screen has them: 0 to the right, 90 straight down. The ring keeps a gap at the bottom (90°, as on the board, where
 * the card with the name sits); the actions share the rest evenly, the first one at the top or just right of it, the rest
 * clockwise.
 */
public final class MenuRing {
    public static final double GAP = 90.0;

    private MenuRing() {
    }

    /** The angle of action {@code index} of {@code count}. */
    public static double angle(int index, int count) {
        if (count <= 1) {
            return -90.0;
        }
        double start = 90.0 + GAP / 2.0;
        double step = (360.0 - GAP) / (count - 1);
        // the evenly spaced spot nearest the top (270), from which the order goes clockwise
        int first = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double off = Math.abs(start + i * step - 270.0);
            if (off < best - 1.0E-6) {
                best = off;
                first = i;
            }
        }
        double angle = start + ((first + index) % count) * step;
        return normalize(angle);
    }

    /** The action the pointer points at from the middle, or -1 when it points into the gap or too close to the middle. */
    public static int pick(double dx, double dy, int count, double deadZone) {
        if (count == 0 || dx * dx + dy * dy < deadZone * deadZone) {
            return -1;
        }
        double pointer = Math.toDegrees(Math.atan2(dy, dx));
        double step = count <= 1 ? 360.0 : (360.0 - GAP) / (count - 1);
        int best = -1;
        double bestOff = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double off = Math.abs(normalize(pointer - angle(i, count)));
            if (off < bestOff) {
                bestOff = off;
                best = i;
            }
        }
        return bestOff <= Math.max(step / 2.0, 30.0) ? best : -1;
    }

    /** -180 to 180. */
    static double normalize(double angle) {
        double a = angle % 360.0;
        if (a > 180.0) {
            a -= 360.0;
        } else if (a <= -180.0) {
            a += 360.0;
        }
        return a;
    }
}
