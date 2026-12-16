package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;

/**
 * Small line icons drawn with shapes, so they are sharp at any size and take any colour. Each is designed on a 16 x 16
 * grid around its centre; {@link #draw} scales it to {@code size}.
 */
public enum Ui6Icon {
    SEARCH, CLOSE, CHECK, CHEVRON_DOWN, CHEVRON_UP, CHEVRON_LEFT, CHEVRON_RIGHT, ARROW_LEFT, ARROW_RIGHT, PLUS, MINUS,
    PLAY, PAUSE, STOP, MORE, USER, USERS, PIN, GEAR, TRASH, DOWNLOAD, UPLOAD, COPY, FOLDER, LOCK, CLOCK, LAYERS, HOME,
    BELL, STAR, SYNC, CAMERA, FLAG, CHAT, USER_PLUS, BLOCK, SEND;

    public void draw(Ui6Canvas c, float cx, float cy, float size, int color) {
        c.push();
        c.translate(cx, cy);
        c.scaleAbout(size / 16.0F, 0.0F, 0.0F);
        this.paint(c, color);
        c.pop();
    }

    private static final float W = 1.5F;

    private static void path(Ui6Canvas c, int color, float... points) {
        c.polyline(points, W, 0.0F, 0.0F, color);
    }

    private static void box(Ui6Canvas c, float x, float y, float w, float h, float radius, int color) {
        c.roundRect(x, y, w, h, radius, 0, W, color);
    }

    private void paint(Ui6Canvas c, int k) {
        switch (this) {
            case SEARCH -> {
                c.ring(-1.2F, -1.2F, 5.2F, W, k);
                path(c, k, 2.6F, 2.6F, 6.0F, 6.0F);
            }
            case CLOSE -> {
                path(c, k, -4.0F, -4.0F, 4.0F, 4.0F);
                path(c, k, -4.0F, 4.0F, 4.0F, -4.0F);
            }
            case CHECK -> path(c, k, -5.0F, 0.3F, -1.6F, 3.8F, 5.0F, -3.5F);
            case CHEVRON_DOWN -> path(c, k, -4.0F, -2.0F, 0.0F, 2.2F, 4.0F, -2.0F);
            case CHEVRON_UP -> path(c, k, -4.0F, 2.0F, 0.0F, -2.2F, 4.0F, 2.0F);
            case CHEVRON_LEFT -> path(c, k, 2.0F, -4.0F, -2.2F, 0.0F, 2.0F, 4.0F);
            case CHEVRON_RIGHT -> path(c, k, -2.0F, -4.0F, 2.2F, 0.0F, -2.0F, 4.0F);
            case ARROW_LEFT -> {
                path(c, k, 6.0F, 0.0F, -6.0F, 0.0F);
                path(c, k, -1.5F, -4.5F, -6.0F, 0.0F, -1.5F, 4.5F);
            }
            case ARROW_RIGHT -> {
                path(c, k, -6.0F, 0.0F, 6.0F, 0.0F);
                path(c, k, 1.5F, -4.5F, 6.0F, 0.0F, 1.5F, 4.5F);
            }
            case PLUS -> {
                path(c, k, -5.0F, 0.0F, 5.0F, 0.0F);
                path(c, k, 0.0F, -5.0F, 0.0F, 5.0F);
            }
            case MINUS -> path(c, k, -5.0F, 0.0F, 5.0F, 0.0F);
            case PLAY -> c.triangle(-3.0F, -4.5F, -3.0F, 4.5F, 4.5F, 0.0F, 1.0F, k);
            case PAUSE -> {
                c.roundRect(-4.5F, -5.0F, 3.0F, 10.0F, 1.0F, k);
                c.roundRect(1.5F, -5.0F, 3.0F, 10.0F, 1.0F, k);
            }
            case STOP -> c.roundRect(-4.5F, -4.5F, 9.0F, 9.0F, 2.0F, k);
            case MORE -> {
                c.circle(-5.0F, 0.0F, 1.4F, k);
                c.circle(0.0F, 0.0F, 1.4F, k);
                c.circle(5.0F, 0.0F, 1.4F, k);
            }
            case USER -> {
                c.ring(0.0F, -3.0F, 3.6F, W, k);
                c.arc(0.0F, 7.5F, 6.6F, W, 270.0F, 180.0F, k);
            }
            case USER_PLUS -> {
                c.ring(-2.5F, -3.0F, 3.4F, W, k);
                c.arc(-2.5F, 7.0F, 5.6F, W, 270.0F, 180.0F, k);
                path(c, k, 3.2F, -1.0F, 7.0F, -1.0F);
                path(c, k, 5.1F, -2.9F, 5.1F, 0.9F);
            }
            case BLOCK -> {
                c.ring(0.0F, 0.0F, 6.2F, W, k);
                path(c, k, -4.0F, -4.0F, 4.0F, 4.0F);
            }
            case SEND -> {
                path(c, k, -5.5F, -5.5F, 6.5F, 0.0F, -5.5F, 5.5F, -3.5F, 0.0F, -5.5F, -5.5F);
                path(c, k, -3.5F, 0.0F, 1.5F, 0.0F);
            }
            case USERS -> {
                c.ring(-2.5F, -3.0F, 3.4F, W, k);
                c.arc(-2.5F, 7.0F, 6.2F, W, 270.0F, 180.0F, k);
                c.arc(3.5F, -3.0F, 3.2F, W, 320.0F, 220.0F, k);
                c.arc(4.0F, 6.5F, 4.5F, W, 0.0F, 90.0F, k);
            }
            case PIN -> {
                c.arc(0.0F, -1.8F, 5.6F, W, 222.0F, 276.0F, k);
                path(c, k, -3.3F, 1.7F, 0.0F, 6.6F, 3.3F, 1.7F);
                c.circle(0.0F, -1.8F, 1.7F, k);
            }
            case GEAR -> {
                c.ring(0.0F, 0.0F, 4.6F, W, k);
                c.circle(0.0F, 0.0F, 1.5F, k);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4.0;
                    float sin = (float) Math.sin(a);
                    float cos = (float) Math.cos(a);
                    c.line(sin * 4.6F, cos * 4.6F, sin * 6.4F, cos * 6.4F, 2.2F, k);
                }
            }
            case TRASH -> {
                path(c, k, -5.5F, -4.0F, 5.5F, -4.0F);
                path(c, k, -2.0F, -4.5F, -2.0F, -6.0F, 2.0F, -6.0F, 2.0F, -4.5F);
                path(c, k, -4.0F, -4.0F, -3.3F, 6.0F, 3.3F, 6.0F, 4.0F, -4.0F);
            }
            case DOWNLOAD -> {
                path(c, k, 0.0F, -6.0F, 0.0F, 2.0F);
                path(c, k, -3.5F, -1.5F, 0.0F, 2.0F, 3.5F, -1.5F);
                path(c, k, -5.5F, 3.0F, -5.5F, 5.5F, 5.5F, 5.5F, 5.5F, 3.0F);
            }
            case UPLOAD -> {
                path(c, k, 0.0F, -5.5F, 0.0F, 2.5F);
                path(c, k, -3.5F, -2.0F, 0.0F, -5.5F, 3.5F, -2.0F);
                path(c, k, -5.5F, 3.0F, -5.5F, 5.5F, 5.5F, 5.5F, 5.5F, 3.0F);
            }
            case COPY -> {
                box(c, -2.0F, -2.0F, 8.0F, 8.0F, 2.0F, k);
                path(c, k, -5.0F, 2.0F, -5.0F, -5.0F, 2.0F, -5.0F);
            }
            case FOLDER -> path(c, k, -6.0F, 5.0F, -6.0F, -4.5F, -2.0F, -4.5F, 0.0F, -2.5F, 6.0F, -2.5F, 6.0F, 5.0F, -6.0F, 5.0F);
            case LOCK -> {
                box(c, -5.0F, -1.0F, 10.0F, 7.0F, 2.0F, k);
                c.arc(0.0F, -2.0F, 3.8F, W, 270.0F, 180.0F, k);
                path(c, k, -3.0F, -2.0F, -3.0F, -1.0F);
                path(c, k, 3.0F, -2.0F, 3.0F, -1.0F);
            }
            case CLOCK -> {
                c.ring(0.0F, 0.0F, 6.5F, W, k);
                path(c, k, 0.0F, -3.5F, 0.0F, 0.0F, 2.8F, 1.8F);
            }
            case LAYERS -> {
                path(c, k, 0.0F, -6.0F, 6.5F, -2.5F, 0.0F, 1.0F, -6.5F, -2.5F, 0.0F, -6.0F);
                path(c, k, -6.5F, 1.5F, 0.0F, 5.0F, 6.5F, 1.5F);
            }
            case HOME -> {
                path(c, k, -6.5F, 0.0F, 0.0F, -5.5F, 6.5F, 0.0F);
                path(c, k, -4.5F, -1.0F, -4.5F, 6.0F, 4.5F, 6.0F, 4.5F, -1.0F);
            }
            case BELL -> {
                c.arc(0.0F, -1.0F, 4.8F, W, 270.0F, 180.0F, k);
                path(c, k, -4.0F, -1.0F, -4.2F, 2.5F, -5.5F, 4.0F, 5.5F, 4.0F, 4.2F, 2.5F, 4.0F, -1.0F);
                path(c, k, -1.2F, 6.0F, 1.2F, 6.0F);
            }
            case STAR -> {
                float[] points = new float[22];
                for (int i = 0; i <= 10; i++) {
                    double a = Math.PI * i / 5.0;
                    float r = i % 2 == 0 ? 6.5F : 2.9F;
                    points[i * 2] = (float) Math.sin(a) * r;
                    points[i * 2 + 1] = -(float) Math.cos(a) * r + 0.5F;
                }

                path(c, k, points);
            }
            case SYNC -> {
                c.arc(0.0F, 0.0F, 6.0F, W, 290.0F, 140.0F, k);
                c.arc(0.0F, 0.0F, 6.0F, W, 110.0F, 140.0F, k);
                path(c, k, 2.2F, -3.8F, 5.2F, -2.8F, 5.8F, -5.8F);
                path(c, k, -2.2F, 3.8F, -5.2F, 2.8F, -5.8F, 5.8F);
            }
            case CAMERA -> {
                box(c, -6.5F, -3.5F, 13.0F, 9.5F, 2.5F, k);
                c.ring(0.0F, 1.2F, 2.8F, W, k);
                path(c, k, -2.5F, -3.5F, -1.5F, -5.5F, 1.5F, -5.5F, 2.5F, -3.5F);
            }
            case FLAG -> {
                path(c, k, -4.5F, -6.0F, -4.5F, 6.5F);
                path(c, k, -4.5F, -5.0F, 5.0F, -5.0F, 2.5F, -1.8F, 5.0F, 1.4F, -4.5F, 1.4F);
            }
            case CHAT -> {
                box(c, -6.0F, -5.5F, 12.0F, 9.0F, 3.0F, k);
                path(c, k, -3.0F, 3.5F, -3.5F, 6.0F, 0.0F, 3.5F);
            }
        }
    }
}
