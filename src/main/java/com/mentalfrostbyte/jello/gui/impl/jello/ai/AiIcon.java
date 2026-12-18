package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

/**
 * The line icons of the Jello AI boards (beta5/ai/gen/common.py {@code SVG}), drawn with canvas shapes on the same
 * 24 x 24 grid, so they are sharp at any size and take any colour.
 */
public enum AiIcon {
    NAV, PAUSE, PLAY, STOP, CHECK, WARN, X, PIN, SEARCH, PLUS, DRAG, CHEVRON, LOCK, CROSSHAIR, KEYBOARD, LIST, GEAR, SHIELD,
    EYE, CLOCK, HOME, BOX, RETRY, MAP, ROUTE,
    // round 2 path looks: the next move (turns worked out from the path, jobs from its parts) and the card states
    STRAIGHT, BEAR_LEFT, BEAR_RIGHT, TURN_LEFT, TURN_RIGHT, U_TURN, BRIDGE, BREAK, SWIM, CLIMB, LEDGE, FLAG, PICK,
    // round 2 settings: the Elytra row (r2-s3)
    WING;

    private static final float W = 2.0F;

    /** Draws the icon with its 24-unit grid scaled to {@code size}, top left at (x, y). */
    public void draw(Ui6Canvas c, float x, float y, float size, int color) {
        c.push();
        c.translate(x, y);
        c.scaleAbout(size / 24.0F, 0.0F, 0.0F);
        this.paint(c, color);
        c.pop();
    }

    /** Draws the icon centred on (cx, cy). */
    public void drawCentered(Ui6Canvas c, float cx, float cy, float size, int color) {
        this.draw(c, cx - size * 0.5F, cy - size * 0.5F, size, color);
    }

    private static void path(Ui6Canvas c, int k, float width, float... points) {
        c.polyline(points, width, 0.0F, 0.0F, k);
    }

    /** Points along a cubic Bezier, end points included. */
    private static float[] curve(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int steps) {
        float[] out = new float[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float u = 1.0F - t;
            out[i * 2] = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3;
            out[i * 2 + 1] = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3;
        }
        return out;
    }

    private void paint(Ui6Canvas c, int k) {
        switch (this) {
            case NAV -> {
                c.triangle(12.0F, 3.0F, 19.0F, 20.0F, 12.0F, 16.0F, 0.0F, k);
                c.triangle(12.0F, 3.0F, 12.0F, 16.0F, 5.0F, 20.0F, 0.0F, k);
            }
            case PAUSE -> {
                c.roundRect(6.0F, 5.0F, 4.0F, 14.0F, 1.0F, k);
                c.roundRect(14.0F, 5.0F, 4.0F, 14.0F, 1.0F, k);
            }
            case PLAY -> c.triangle(7.0F, 4.5F, 7.0F, 19.5F, 20.0F, 12.0F, 0.0F, k);
            case STOP -> c.roundRect(6.0F, 6.0F, 12.0F, 12.0F, 2.0F, k);
            case CHECK -> path(c, k, 2.6F, 5.0F, 12.5F, 9.5F, 17.0F, 19.0F, 7.5F);
            case WARN -> {
                path(c, k, W, 12.0F, 3.0F, 22.0F, 20.0F, 2.0F, 20.0F, 12.0F, 3.0F);
                path(c, k, W, 12.0F, 9.0F, 12.0F, 14.0F);
                c.circle(12.0F, 17.0F, 1.2F, k);
            }
            case X -> {
                path(c, k, 2.4F, 6.0F, 6.0F, 18.0F, 18.0F);
                path(c, k, 2.4F, 18.0F, 6.0F, 6.0F, 18.0F);
            }
            case PIN -> {
                c.circle(12.0F, 9.0F, 7.0F, k);
                c.triangle(5.6F, 11.6F, 18.4F, 11.6F, 12.0F, 22.0F, 0.0F, k);
                c.circle(12.0F, 9.0F, 2.6F, 0xFFFFFFFF);
            }
            case SEARCH -> {
                c.ring(11.0F, 11.0F, 7.5F, W, k);
                path(c, k, W, 16.0F, 16.0F, 21.0F, 21.0F);
            }
            case PLUS -> {
                path(c, k, 2.2F, 12.0F, 5.0F, 12.0F, 19.0F);
                path(c, k, 2.2F, 5.0F, 12.0F, 19.0F, 12.0F);
            }
            case DRAG -> {
                for (int row = 0; row < 3; row++) {
                    c.circle(9.0F, 6.0F + row * 6.0F, 1.5F, k);
                    c.circle(15.0F, 6.0F + row * 6.0F, 1.5F, k);
                }
            }
            case CHEVRON -> path(c, k, W, 9.0F, 5.0F, 16.0F, 12.0F, 9.0F, 19.0F);
            case LOCK -> {
                c.roundRect(5.0F, 10.5F, 14.0F, 10.0F, 2.0F, k);
                c.arc(12.0F, 8.5F, 5.0F, W, 270.0F, 180.0F, k);
                path(c, k, W, 8.0F, 8.5F, 8.0F, 10.5F);
                path(c, k, W, 16.0F, 8.5F, 16.0F, 10.5F);
            }
            case CROSSHAIR -> {
                c.ring(12.0F, 12.0F, 9.0F, W, k);
                path(c, k, W, 12.0F, 2.0F, 12.0F, 7.0F);
                path(c, k, W, 12.0F, 17.0F, 12.0F, 22.0F);
                path(c, k, W, 2.0F, 12.0F, 7.0F, 12.0F);
                path(c, k, W, 17.0F, 12.0F, 22.0F, 12.0F);
            }
            case KEYBOARD -> {
                c.roundRect(2.5F, 6.0F, 19.0F, 12.0F, 2.0F, 0, 1.8F, k);
                for (int i = 0; i < 5; i++) {
                    path(c, k, 1.8F, 6.0F + i * 3.0F, 10.0F, 7.0F + i * 3.0F, 10.0F);
                }
                path(c, k, 1.8F, 7.0F, 14.0F, 17.0F, 14.0F);
            }
            case LIST -> {
                for (int i = 0; i < 3; i++) {
                    path(c, k, W, 8.0F, 6.0F + i * 6.0F, 20.0F, 6.0F + i * 6.0F);
                    c.circle(4.0F, 6.0F + i * 6.0F, 1.3F, k);
                }
            }
            case GEAR -> {
                c.ring(12.0F, 12.0F, 4.2F, W, k);
                path(c, k, W, 12.0F, 2.5F, 12.0F, 5.5F);
                path(c, k, W, 12.0F, 18.5F, 12.0F, 21.5F);
                path(c, k, W, 2.5F, 12.0F, 5.5F, 12.0F);
                path(c, k, W, 18.5F, 12.0F, 21.5F, 12.0F);
                path(c, k, W, 5.3F, 5.3F, 7.4F, 7.4F);
                path(c, k, W, 16.6F, 16.6F, 18.7F, 18.7F);
                path(c, k, W, 5.3F, 18.7F, 7.4F, 16.6F);
                path(c, k, W, 16.6F, 7.4F, 18.7F, 5.3F);
            }
            case SHIELD -> {
                path(c, k, W, 4.0F, 11.5F, 4.0F, 5.5F, 12.0F, 2.5F, 20.0F, 5.5F, 20.0F, 11.5F);
                path(c, k, W, curve(20.0F, 11.5F, 20.0F, 16.5F, 16.5F, 20.0F, 12.0F, 21.5F, 10));
                path(c, k, W, curve(12.0F, 21.5F, 7.5F, 20.0F, 4.0F, 16.5F, 4.0F, 11.5F, 10));
            }
            case EYE -> {
                path(c, k, 1.9F, curve(2.0F, 12.0F, 5.0F, 7.0F, 8.0F, 5.5F, 12.0F, 5.5F, 10));
                path(c, k, 1.9F, curve(12.0F, 5.5F, 16.0F, 5.5F, 19.0F, 7.0F, 22.0F, 12.0F, 10));
                path(c, k, 1.9F, curve(22.0F, 12.0F, 19.0F, 17.0F, 16.0F, 18.5F, 12.0F, 18.5F, 10));
                path(c, k, 1.9F, curve(12.0F, 18.5F, 8.0F, 18.5F, 5.0F, 17.0F, 2.0F, 12.0F, 10));
                c.circle(12.0F, 12.0F, 3.0F, k);
            }
            case CLOCK -> {
                c.ring(12.0F, 12.0F, 9.45F, 1.9F, k);
                path(c, k, 1.9F, 12.0F, 7.0F, 12.0F, 12.0F, 15.5F, 14.0F);
            }
            case HOME -> {
                path(c, k, W, 3.5F, 11.0F, 12.0F, 4.0F, 20.5F, 11.0F);
                path(c, k, W, 6.0F, 9.5F, 6.0F, 20.0F, 18.0F, 20.0F, 18.0F, 9.5F);
            }
            case BOX -> {
                path(c, k, 1.8F, 12.0F, 3.0F, 20.0F, 7.5F, 20.0F, 16.5F, 12.0F, 21.0F, 4.0F, 16.5F, 4.0F, 7.5F, 12.0F, 3.0F);
                path(c, k, 1.8F, 4.0F, 7.5F, 12.0F, 12.0F, 20.0F, 7.5F);
                path(c, k, 1.8F, 12.0F, 12.0F, 12.0F, 21.0F);
            }
            case RETRY -> {
                c.arc(12.0F, 12.0F, 8.0F, W, 45.0F, 280.0F, k);
                path(c, k, W, 19.0F, 4.0F, 19.0F, 8.0F, 15.0F, 8.0F);
            }
            case MAP -> {
                path(c, k, 1.8F, 3.0F, 6.0F, 9.0F, 4.0F, 15.0F, 6.0F, 21.0F, 4.0F, 21.0F, 18.0F, 15.0F, 20.0F, 9.0F, 18.0F, 3.0F, 20.0F, 3.0F, 6.0F);
                path(c, k, 1.8F, 9.0F, 4.0F, 9.0F, 18.0F);
                path(c, k, 1.8F, 15.0F, 6.0F, 15.0F, 20.0F);
            }
            case ROUTE -> {
                c.circle(6.0F, 18.0F, 2.4F, k);
                c.circle(18.0F, 6.0F, 2.4F, k);
                c.polyline(new float[]{8.0F, 18.0F, 15.0F, 18.0F}, W, 2.5F, 2.5F, k);
                c.polyline(curve(15.0F, 18.0F, 19.0F, 18.0F, 19.0F, 12.0F, 15.0F, 12.0F, 6), W, 2.5F, 2.5F, k);
                c.polyline(new float[]{15.0F, 12.0F, 9.0F, 12.0F}, W, 2.5F, 2.5F, k);
                c.polyline(curve(9.0F, 12.0F, 5.0F, 12.0F, 5.0F, 6.0F, 9.0F, 6.0F, 6), W, 2.5F, 2.5F, k);
                c.polyline(new float[]{9.0F, 6.0F, 16.0F, 6.0F}, W, 2.5F, 2.5F, k);
            }
            case STRAIGHT -> {
                path(c, k, 2.6F, 12.0F, 21.0F, 12.0F, 8.0F);
                c.triangle(12.0F, 2.5F, 18.0F, 10.0F, 6.0F, 10.0F, 0.0F, k);
            }
            case BEAR_LEFT, BEAR_RIGHT -> {
                boolean m = this == BEAR_RIGHT;
                path(c, k, 2.6F, mx(m, 14.0F), 21.0F, mx(m, 14.0F), 13.0F, mx(m, 8.5F), 7.5F);
                c.triangle(mx(m, 4.5F), 3.5F, mx(m, 13.0F), 4.5F, mx(m, 5.5F), 12.0F, 0.0F, k);
            }
            case TURN_LEFT, TURN_RIGHT -> {
                boolean m = this == TURN_RIGHT;
                path(c, k, 2.6F, mx(m, 16.0F), 21.0F, mx(m, 16.0F), 10.0F, mx(m, 8.0F), 10.0F);
                c.triangle(mx(m, 2.5F), 10.0F, mx(m, 9.0F), 4.0F, mx(m, 9.0F), 16.0F, 0.0F, k);
            }
            case U_TURN -> {
                path(c, k, 2.6F, 16.0F, 21.0F, 16.0F, 10.0F);
                c.polyline(curve(16.0F, 10.0F, 16.0F, 4.5F, 8.0F, 4.5F, 8.0F, 10.0F, 8), 2.6F, 0.0F, 0.0F, k);
                path(c, k, 2.6F, 8.0F, 10.0F, 8.0F, 13.5F);
                c.triangle(8.0F, 20.5F, 3.0F, 13.0F, 13.0F, 13.0F, 0.0F, k);
            }
            case BRIDGE -> {
                c.roundRect(3.0F, 12.0F, 18.0F, 8.0F, 1.5F, 0, W, k);
                path(c, k, W, 12.0F, 4.0F, 12.0F, 12.0F);
                path(c, k, W, 8.0F, 7.5F, 12.0F, 4.0F, 16.0F, 7.5F);
            }
            case BREAK -> {
                c.roundRect(4.0F, 4.0F, 16.0F, 16.0F, 1.5F, 0, W, k);
                path(c, k, 1.8F, 9.0F, 4.5F, 12.5F, 10.0F, 10.0F, 13.0F, 14.5F, 19.5F);
            }
            case SWIM -> {
                for (float y : new float[]{9.0F, 15.0F}) {
                    c.polyline(curve(3.0F, y, 7.0F, y - 4.0F, 9.0F, y + 4.0F, 12.0F, y, 6), W, 0.0F, 0.0F, k);
                    c.polyline(curve(12.0F, y, 15.0F, y - 4.0F, 17.0F, y + 4.0F, 21.0F, y, 6), W, 0.0F, 0.0F, k);
                }
            }
            case CLIMB -> {
                path(c, k, W, 7.0F, 3.0F, 7.0F, 21.0F);
                path(c, k, W, 17.0F, 3.0F, 17.0F, 21.0F);
                for (float y : new float[]{7.0F, 12.0F, 17.0F}) {
                    path(c, k, W, 7.0F, y, 17.0F, y);
                }
            }
            case LEDGE -> {
                path(c, k, 2.6F, 4.0F, 20.0F, 20.0F, 20.0F);
                path(c, k, 2.6F, 12.0F, 17.0F, 12.0F, 9.0F);
                c.triangle(12.0F, 2.5F, 18.0F, 10.0F, 6.0F, 10.0F, 0.0F, k);
            }
            case FLAG -> {
                path(c, k, 2.4F, 6.0F, 3.0F, 6.0F, 21.0F);
                c.triangle(6.0F, 3.5F, 19.0F, 8.0F, 6.0F, 12.5F, 0.0F, k);
            }
            case PICK -> {
                c.polyline(curve(4.0F, 9.0F, 9.0F, 3.0F, 15.0F, 3.0F, 20.0F, 9.0F, 8), 2.4F, 0.0F, 0.0F, k);
                path(c, k, 2.4F, 12.0F, 5.0F, 12.0F, 21.0F);
            }
            case WING -> {
                // an elytra from behind: two wings hung from the shoulders, meeting in a notch at the middle
                path(c, k, W, 12.0F, 8.0F, 9.0F, 5.0F, 3.5F, 5.0F, 3.5F, 9.5F);
                path(c, k, W, curve(3.5F, 9.5F, 3.5F, 14.0F, 6.5F, 18.5F, 11.0F, 20.5F, 10));
                path(c, k, W, 12.0F, 8.0F, 15.0F, 5.0F, 20.5F, 5.0F, 20.5F, 9.5F);
                path(c, k, W, curve(20.5F, 9.5F, 20.5F, 14.0F, 17.5F, 18.5F, 13.0F, 20.5F, 10));
                path(c, k, W, 11.0F, 20.5F, 12.0F, 8.0F, 13.0F, 20.5F);
            }
        }
    }

    /** {@code x} mirrored about the grid's middle when {@code mirror} (the right-hand turn glyphs). */
    private static float mx(boolean mirror, float x) {
        return mirror ? 24.0F - x : x;
    }

    /** The glyph of a turn by its signed angle in degrees (positive: right), as {@code AiRoute} names turns. */
    public static AiIcon turn(float degrees) {
        float a = Math.abs(degrees);
        boolean right = degrees > 0;
        if (a < 28.0F) {
            return STRAIGHT;
        }

        if (a < 65.0F) {
            return right ? BEAR_RIGHT : BEAR_LEFT;
        }

        return a < 140.0F ? right ? TURN_RIGHT : TURN_LEFT : U_TURN;
    }
}
