package com.mentalfrostbyte.jello.network.ui;

import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;

/** The SVG path commands the boards' icons use: M L H V C Q A Z, absolute and relative. */
final class SvgPath {
    private final String text;
    private int at;

    private SvgPath(String text) {
        this.text = text;
    }

    static Path2D.Double parse(String text) {
        return new SvgPath(text).run();
    }

    private Path2D.Double run() {
        Path2D.Double path = new Path2D.Double();
        double x = 0;
        double y = 0;
        double startX = 0;
        double startY = 0;
        double controlX = 0;
        double controlY = 0;
        char command = 'M';
        while (skip()) {
            char next = this.text.charAt(this.at);
            if (Character.isLetter(next)) {
                command = next;
                this.at++;
            }

            boolean relative = Character.isLowerCase(command);
            double ox = relative ? x : 0;
            double oy = relative ? y : 0;
            char kind = Character.toUpperCase(command);
            switch (kind) {
                case 'M' -> {
                    x = ox + number();
                    y = oy + number();
                    path.moveTo(x, y);
                    startX = x;
                    startY = y;
                    command = relative ? 'l' : 'L';
                }
                case 'L' -> {
                    x = ox + number();
                    y = oy + number();
                    path.lineTo(x, y);
                }
                case 'H' -> {
                    x = ox + number();
                    path.lineTo(x, y);
                }
                case 'V' -> {
                    y = oy + number();
                    path.lineTo(x, y);
                }
                case 'C', 'S' -> {
                    double x1 = kind == 'C' ? ox + number() : 2 * x - controlX;
                    double y1 = kind == 'C' ? oy + number() : 2 * y - controlY;
                    double x2 = ox + number();
                    double y2 = oy + number();
                    x = ox + number();
                    y = oy + number();
                    path.curveTo(x1, y1, x2, y2, x, y);
                    controlX = x2;
                    controlY = y2;
                    continue;
                }
                case 'Q' -> {
                    double x1 = ox + number();
                    double y1 = oy + number();
                    x = ox + number();
                    y = oy + number();
                    path.quadTo(x1, y1, x, y);
                }
                case 'A' -> {
                    double rx = number();
                    double ry = number();
                    double angle = number();
                    boolean large = flag();
                    boolean sweep = flag();
                    double toX = ox + number();
                    double toY = oy + number();
                    arc(path, x, y, rx, ry, angle, large, sweep, toX, toY);
                    x = toX;
                    y = toY;
                }
                case 'Z' -> {
                    path.closePath();
                    x = startX;
                    y = startY;
                }
                default -> throw new IllegalArgumentException("Unsupported path command " + command);
            }

            controlX = x;
            controlY = y;
        }

        return path;
    }

    private boolean skip() {
        while (this.at < this.text.length()) {
            char c = this.text.charAt(this.at);
            if (c != ' ' && c != ',') {
                return true;
            }

            this.at++;
        }

        return false;
    }

    private double number() {
        skip();
        int start = this.at;
        boolean dot = false;
        if (this.at < this.text.length() && (this.text.charAt(this.at) == '-' || this.text.charAt(this.at) == '+')) {
            this.at++;
        }

        while (this.at < this.text.length()) {
            char c = this.text.charAt(this.at);
            if (Character.isDigit(c)) {
                this.at++;
            } else if (c == '.' && !dot) {
                dot = true;
                this.at++;
            } else {
                break;
            }
        }

        return Double.parseDouble(this.text.substring(start, this.at));
    }

    /** An arc flag is a single digit, which SVG lets run into the next number. */
    private boolean flag() {
        skip();
        return this.text.charAt(this.at++) == '1';
    }

    /** The SVG endpoint form of an elliptical arc, turned into a centre form (SVG 1.1, appendix F.6). */
    private static void arc(Path2D path, double x0, double y0, double rx, double ry, double degrees, boolean large,
                            boolean sweep, double x1, double y1) {
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (rx == 0 || ry == 0 || x0 == x1 && y0 == y1) {
            path.lineTo(x1, y1);
            return;
        }

        double phi = Math.toRadians(degrees);
        double cos = Math.cos(phi);
        double sin = Math.sin(phi);
        double dx = (x0 - x1) / 2;
        double dy = (y0 - y1) / 2;
        double px = cos * dx + sin * dy;
        double py = -sin * dx + cos * dy;
        double over = px * px / (rx * rx) + py * py / (ry * ry);
        if (over > 1) {
            rx *= Math.sqrt(over);
            ry *= Math.sqrt(over);
        }

        double numerator = rx * rx * ry * ry - rx * rx * py * py - ry * ry * px * px;
        double factor = Math.sqrt(Math.max(0, numerator / (rx * rx * py * py + ry * ry * px * px)));
        if (large == sweep) {
            factor = -factor;
        }

        double cx = factor * rx * py / ry;
        double cy = -factor * ry * px / rx;
        double start = Math.toDegrees(Math.atan2((py - cy) / ry, (px - cx) / rx));
        double end = Math.toDegrees(Math.atan2((-py - cy) / ry, (-px - cx) / rx));
        double extent = end - start;
        if (!sweep && extent > 0) {
            extent -= 360;
        } else if (sweep && extent < 0) {
            extent += 360;
        }

        double centreX = cos * cx - sin * cy + (x0 + x1) / 2;
        double centreY = sin * cx + cos * cy + (y0 + y1) / 2;
        // Java2D measures angles the other way round from SVG's y-down sweep.
        Arc2D.Double arc = new Arc2D.Double(centreX - rx, centreY - ry, rx * 2, ry * 2, -start, -extent, Arc2D.OPEN);
        path.append(AffineTransform.getRotateInstance(phi, centreX, centreY).createTransformedShape(arc)
                .getPathIterator(null), true);
    }
}
