package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

/**
 * Lane UX's line-icon set: one consistent family (24-unit grid, round caps and joins, 2-unit strokes, a few filled
 * glyphs for media controls), drawn as anti-aliased vectors at native resolution through {@link UxRender}, so they
 * stay crisp at every GUI scale. Every UX feature uses these and no bitmap icons.
 */
public enum UxIcons {
    SEARCH, MODULE, SETTING, WAYPOINT, COMMAND, FRIEND, PLAY, PAUSE, NEXT, PREV, REPEAT, REPEAT_ONE, SHUFFLE, VOLUME,
    STOP, CHECK, CROSS, MORE, PLUS, MINUS, RECENTER, GO, PIN, COPY, EDIT, KEY, MUSIC, INFO, SHIELD, POWER, CLOCK, HUD,
    MAP, LIST, CHEVRON_LEFT, CHEVRON_RIGHT, RETURN, ALERT, CALC, PUZZLE, FOLDER, LOCK, RESTART;

    /** Draws the icon centred on (cx, cy), {@code size} units tall, in {@code color}. */
    public void draw(float cx, float cy, float size, int color) {
        this.paint(new CompatPen(cx - size / 2.0F, cy - size / 2.0F, size / 24.0F, color));
    }

    /** The same icon on a UI 6 canvas. */
    public void draw(Ui6Canvas c, float cx, float cy, float size, int color) {
        this.paint(new CanvasPen(c, cx - size / 2.0F, cy - size / 2.0F, size / 24.0F, color));
    }

    private void paint(Pen p) {
        switch (this) {
            case CALC -> {
                p.roundRect(4.5F, 2, 15, 20, 3);
                p.line(8, 7, 16, 7);
                for (int y = 12; y <= 17; y += 5) {
                    p.dot(8.5F, y, 1.4F);
                    p.dot(12, y, 1.4F);
                    p.dot(15.5F, y, 1.4F);
                }
            }
            case SEARCH -> {
                p.ring(11, 11, 7);
                p.line(21, 21, 16.2F, 16.2F);
            }
            case MODULE -> {
                p.roundRect(1.5F, 6, 21, 12, 6);
                p.dot(16.5F, 12, 3.2F);
            }
            case SETTING -> {
                p.line(4, 21, 4, 14);
                p.line(4, 10, 4, 3);
                p.line(12, 21, 12, 12);
                p.line(12, 8, 12, 3);
                p.line(20, 21, 20, 16);
                p.line(20, 12, 20, 3);
                p.line(1.5F, 14, 6.5F, 14);
                p.line(9.5F, 8, 14.5F, 8);
                p.line(17.5F, 16, 22.5F, 16);
            }
            case WAYPOINT -> {
                p.arc(12, 10, 8, 220, 500);
                p.poly(12 + 8 * sin(220), 10 - 8 * cos(220), 12, 22, 12 + 8 * sin(140), 10 - 8 * cos(140));
                p.ring(12, 10, 3);
            }
            case COMMAND -> {
                p.poly(4, 17, 10, 11, 4, 5);
                p.line(12, 19, 20, 19);
            }
            case FRIEND -> {
                p.ring(12, 7.5F, 4);
                p.arc(12, 22, 8, -75, 75);
            }
            case PLAY -> p.fill(7, 4, 20, 12, 7, 20);
            case PAUSE -> {
                p.box(6, 4.5F, 4, 15, 1);
                p.box(14, 4.5F, 4, 15, 1);
            }
            case NEXT -> {
                p.fill(5, 5, 15, 12, 5, 19);
                p.box(16.5F, 5, 2.5F, 14, 1);
            }
            case PREV -> {
                p.fill(19, 5, 9, 12, 19, 19);
                p.box(5, 5, 2.5F, 14, 1);
            }
            case REPEAT, REPEAT_ONE -> {
                p.poly(17, 1, 21, 5, 17, 9);
                p.poly(3, 11, 3, 9);
                p.arc(7, 9, 4, 270, 360);
                p.line(7, 5, 21, 5);
                p.poly(7, 23, 3, 19, 7, 15);
                p.poly(21, 13, 21, 15);
                p.arc(17, 15, 4, 90, 180);
                p.line(17, 19, 3, 19);
                if (this == REPEAT_ONE) {
                    p.line(12, 9.5F, 12, 14.5F);
                }
            }
            case SHUFFLE -> {
                p.poly(16, 3, 21, 3, 21, 8);
                p.line(4, 20, 21, 3);
                p.poly(21, 16, 21, 21, 16, 21);
                p.line(15, 15, 21, 21);
                p.line(4, 4, 9, 9);
            }
            case VOLUME -> {
                p.fill(2, 9, 6, 9, 6, 15, 2, 15);
                p.fill(6, 9, 11, 5, 11, 19, 6, 15);
                p.arc(11, 12, 5, 45, 135);
                p.arc(11, 12, 9, 40, 140);
            }
            case STOP -> p.box(5, 5, 14, 14, 2.5F);
            case CHECK -> p.poly(20, 6, 9, 17, 4, 12);
            case CROSS -> {
                p.line(18, 6, 6, 18);
                p.line(6, 6, 18, 18);
            }
            case MORE -> {
                p.dot(5, 12, 2);
                p.dot(12, 12, 2);
                p.dot(19, 12, 2);
            }
            case PLUS -> {
                p.line(12, 5, 12, 19);
                p.line(5, 12, 19, 12);
            }
            case MINUS -> p.line(5, 12, 19, 12);
            case RECENTER -> {
                p.ring(12, 12, 7);
                p.dot(12, 12, 2.5F);
                p.line(12, 1.5F, 12, 4.5F);
                p.line(12, 19.5F, 12, 22.5F);
                p.line(1.5F, 12, 4.5F, 12);
                p.line(19.5F, 12, 22.5F, 12);
            }
            case GO -> {
                p.fill(3, 11, 22, 2, 11, 13);
                p.fill(11, 13, 22, 2, 13, 21);
            }
            case PIN -> p.poly(19, 21, 12, 16, 5, 21, 5, 5, 7, 3, 17, 3, 19, 5, 19, 21);
            case COPY -> {
                p.roundRect(9, 9, 13, 13, 2);
                p.poly(5, 15, 4, 15, 2, 13, 2, 4, 4, 2, 13, 2, 15, 4, 15, 5);
            }
            case EDIT -> p.poly(17, 3, 21, 7, 8, 20, 3, 21, 4, 16, 17, 3);
            case KEY -> {
                p.roundRect(2, 6, 20, 12, 2);
                p.dot(6, 10, 1.1F);
                p.dot(10, 10, 1.1F);
                p.dot(14, 10, 1.1F);
                p.dot(18, 10, 1.1F);
                p.line(7, 14, 17, 14);
            }
            case MUSIC -> {
                p.poly(9, 18, 9, 5, 21, 3, 21, 16);
                p.ring(6, 18, 3);
                p.ring(18, 16, 3);
            }
            case INFO -> {
                p.ring(12, 12, 10);
                p.line(12, 16, 12, 11.5F);
                p.dot(12, 8, 1.3F);
            }
            case SHIELD -> p.poly(12, 22, 7, 19, 4, 13, 4, 5, 12, 2, 20, 5, 20, 13, 17, 19, 12, 22);
            case POWER -> {
                p.arc(12, 13, 9, 40, 320);
                p.line(12, 2, 12, 12);
            }
            case CLOCK -> {
                p.ring(12, 12, 10);
                p.poly(12, 6, 12, 12, 16, 14);
            }
            case HUD -> {
                p.roundRect(3, 3, 18, 18, 2);
                p.line(3, 9, 21, 9);
                p.line(9, 21, 9, 9);
            }
            case MAP -> {
                p.poly(1, 6, 8, 2, 16, 6, 23, 2, 23, 18, 16, 22, 8, 18, 1, 22, 1, 6);
                p.line(8, 2, 8, 18);
                p.line(16, 6, 16, 22);
            }
            case LIST -> {
                p.line(8, 6, 21, 6);
                p.line(8, 12, 21, 12);
                p.line(8, 18, 21, 18);
                p.dot(3.5F, 6, 1.3F);
                p.dot(3.5F, 12, 1.3F);
                p.dot(3.5F, 18, 1.3F);
            }
            case CHEVRON_LEFT -> p.poly(15, 18, 9, 12, 15, 6);
            case CHEVRON_RIGHT -> p.poly(9, 18, 15, 12, 9, 6);
            case RETURN -> {
                p.poly(9, 10, 4, 15, 9, 20);
                p.poly(20, 4, 20, 11);
                p.arc(16, 11, 4, 90, 180);
                p.line(16, 15, 4, 15);
            }
            case ALERT -> {
                p.poly(10.3F, 3.9F, 1.8F, 18, 3.5F, 21, 20.5F, 21, 22.2F, 18, 13.7F, 3.9F, 10.3F, 3.9F);
                p.line(12, 9, 12, 13);
                p.dot(12, 17, 1.3F);
            }
            case PUZZLE -> {
                // A piece with a knob on top and one on the right: plugins.
                p.poly(8.1F, 7, 3, 7, 3, 21, 17, 21, 17, 15.8F);
                p.arc(10, 5.2F, 2.6F, 226, 494);
                p.line(11.9F, 7, 17, 7);
                p.line(17, 7, 17, 12.2F);
                p.arc(18.8F, 14, 2.6F, 314, 586);
            }
            case FOLDER -> p.poly(2, 5, 9, 5, 11, 8, 22, 8, 22, 20, 2, 20, 2, 5);
            case LOCK -> {
                p.roundRect(4, 10.5F, 16, 11, 2);
                p.line(7.5F, 10.5F, 7.5F, 7.5F);
                p.arc(12, 7.5F, 4.5F, 270, 450);
                p.line(16.5F, 7.5F, 16.5F, 10.5F);
            }
            case RESTART -> {
                p.arc(12, 12, 8, 313, 630);
                p.poly(4, 3.5F, 4, 8.5F, 9, 8.5F);
            }
        }
    }

    private static float sin(float deg) {
        return (float) Math.sin(Math.toRadians(deg));
    }

    private static float cos(float deg) {
        return (float) Math.cos(Math.toRadians(deg));
    }

    /** The shapes the icons are made of, on a 24-unit grid. */
    private abstract static class Pen {
        final float ox;
        final float oy;
        final float k;
        final int color;

        Pen(float ox, float oy, float k, int color) {
            this.ox = ox;
            this.oy = oy;
            this.k = k;
            this.color = color;
        }

        float x(float v) {
            return this.ox + v * this.k;
        }

        float y(float v) {
            return this.oy + v * this.k;
        }

        float stroke() {
            return 2.0F * this.k;
        }

        float[] map(float... pts) {
            float[] m = new float[pts.length];
            for (int i = 0; i < pts.length; i += 2) {
                m[i] = x(pts[i]);
                m[i + 1] = y(pts[i + 1]);
            }
            return m;
        }

        abstract void line(float x1, float y1, float x2, float y2);

        abstract void poly(float... pts);

        abstract void ring(float cx, float cy, float r);

        abstract void arc(float cx, float cy, float r, float a0, float a1);

        abstract void dot(float cx, float cy, float r);

        abstract void fill(float... pts);

        abstract void box(float bx, float by, float w, float h, float r);

        abstract void roundRect(float bx, float by, float w, float h, float r);
    }

    /** On the old renderer, for the screens not ported yet. */
    private static final class CompatPen extends Pen {
        CompatPen(float ox, float oy, float k, int color) {
            super(ox, oy, k, color);
        }

        @Override
        void line(float x1, float y1, float x2, float y2) {
            UxRender.line(x(x1), y(y1), x(x2), y(y2), stroke(), this.color, true);
        }

        @Override
        void poly(float... pts) {
            UxRender.polyline(map(pts), stroke(), this.color);
        }

        @Override
        void ring(float cx, float cy, float r) {
            UxRender.arc(x(cx), y(cy), r * this.k, stroke(), 0, 360, this.color);
        }

        @Override
        void arc(float cx, float cy, float r, float a0, float a1) {
            UxRender.arc(x(cx), y(cy), r * this.k, stroke(), a0, a1, this.color);
            float s0 = sin(a0), c0 = cos(a0), s1 = sin(a1), c1 = cos(a1);
            UxRender.circle(x(cx + s0 * r), y(cy - c0 * r), stroke() / 2.0F, this.color);
            UxRender.circle(x(cx + s1 * r), y(cy - c1 * r), stroke() / 2.0F, this.color);
        }

        @Override
        void dot(float cx, float cy, float r) {
            UxRender.circle(x(cx), y(cy), r * this.k, this.color);
        }

        @Override
        void fill(float... pts) {
            UxRender.convex(map(pts), this.color);
        }

        @Override
        void box(float bx, float by, float w, float h, float r) {
            UxRender.round(x(bx), y(by), w * this.k, h * this.k, r * this.k, this.color);
        }

        @Override
        void roundRect(float bx, float by, float w, float h, float r) {
            UxRender.roundStroke(x(bx), y(by), w * this.k, h * this.k, r * this.k, stroke(), this.color);
        }
    }

    /** On UI 6, whose arcs and rings are drawn inside their radius and already have round ends. */
    private static final class CanvasPen extends Pen {
        private final Ui6Canvas c;

        CanvasPen(Ui6Canvas c, float ox, float oy, float k, int color) {
            super(ox, oy, k, color);
            this.c = c;
        }

        @Override
        void line(float x1, float y1, float x2, float y2) {
            this.c.line(x(x1), y(y1), x(x2), y(y2), stroke(), this.color);
        }

        @Override
        void poly(float... pts) {
            this.c.polyline(map(pts), stroke(), 0.0F, 0.0F, this.color);
        }

        @Override
        void ring(float cx, float cy, float r) {
            this.c.ring(x(cx), y(cy), r * this.k + stroke() / 2.0F, stroke(), this.color);
        }

        @Override
        void arc(float cx, float cy, float r, float a0, float a1) {
            this.c.arc(x(cx), y(cy), r * this.k + stroke() / 2.0F, stroke(), a0, a1 - a0, this.color);
        }

        @Override
        void dot(float cx, float cy, float r) {
            this.c.circle(x(cx), y(cy), r * this.k, this.color);
        }

        @Override
        void fill(float... pts) {
            float[] m = map(pts);
            for (int i = 2; i + 3 < m.length; i += 2) {
                this.c.triangle(m[0], m[1], m[i], m[i + 1], m[i + 2], m[i + 3], 0.0F, this.color);
            }
        }

        @Override
        void box(float bx, float by, float w, float h, float r) {
            this.c.roundRect(x(bx), y(by), w * this.k, h * this.k, r * this.k, this.color);
        }

        @Override
        void roundRect(float bx, float by, float w, float h, float r) {
            float half = stroke() / 2.0F;
            this.c.roundRect(x(bx) - half, y(by) - half, w * this.k + stroke(), h * this.k + stroke(), r * this.k + half, 0,
                    stroke(), this.color);
        }
    }
}
