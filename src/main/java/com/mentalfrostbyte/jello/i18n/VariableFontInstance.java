package com.mentalfrostbyte.jello.i18n;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * A static TrueType font cut from a variable one at one point on its axes (beta 5).
 *
 * <p>Java draws only a variable font's default instance. Jello's downloaded language fonts have the wrong default:
 * Noto Sans SC and JP default to Thin (wght 100), and Inter to Regular. The client needs each font at the weight of
 * the Jello face it stands in for.
 *
 * <p>How the instance is made:
 * <ul>
 *   <li>The axis values are normalised through {@code fvar} and {@code avar}.</li>
 *   <li>{@code gvar}'s deltas are added to every glyph's points, including the inferred deltas of untouched points,
 *   and to its phantom points: the advance widths come from those. For these fonts the phantom points agree with
 *   {@code HVAR}.</li>
 *   <li>The result is written as a plain {@code glyf} font, without the variation tables or the hinting.</li>
 * </ul>
 *
 * <p>It follows the OpenType spec's rules as fontTools' instancer applies them, and matches that instancer's output
 * for the three fonts.
 */
final class VariableFontInstance {
    /** Tables that only make sense with variations or with the hinting dropped here. */
    private static final Set<String> DROP = Set.of("fvar", "gvar", "avar", "HVAR", "VVAR", "MVAR", "STAT", "cvar", "fpgm", "prep",
            "cvt ", "hdmx", "LTSH", "VDMX", "DSIG");

    private final byte[] font;
    private final ByteBuffer in;
    private final Map<String, int[]> tables = new TreeMap<>();
    private final int numGlyphs;
    private final boolean longLoca;
    private final int[] advance;
    private final int[] lsb;
    private final double[] coords;
    private final int gvar;
    private final int axisCount;
    private final double[][] shared;
    private final int[] variationOffsets;
    private final int variationData;

    /** The instanced glyphs (null until made), their new advances, and their bounding boxes {xMin, yMin, xMax, yMax}. */
    private final byte[][] glyphs;
    private final int[] newAdvance;
    private final int[] newLsb;
    private final int[][] boxes;

    private VariableFontInstance(byte[] font, Map<String, Float> location) {
        this.font = font;
        this.in = ByteBuffer.wrap(font).order(ByteOrder.BIG_ENDIAN);
        int count = this.u16(4);
        for (int i = 0; i < count; i++) {
            int record = 12 + 16 * i;
            String tag = new String(font, record, 4, StandardCharsets.ISO_8859_1);
            this.tables.put(tag, new int[]{this.in.getInt(record + 8), this.in.getInt(record + 12)});
        }
        for (String needed : List.of("head", "hhea", "hmtx", "maxp", "loca", "glyf", "fvar")) {
            if (!this.tables.containsKey(needed)) {
                throw new IllegalArgumentException("not a variable TrueType font: no " + needed);
            }
        }

        this.numGlyphs = this.u16(this.at("maxp") + 4);
        this.longLoca = this.in.getShort(this.at("head") + 50) != 0;
        int metrics = this.u16(this.at("hhea") + 34);
        int hmtx = this.at("hmtx");
        this.advance = new int[this.numGlyphs];
        this.lsb = new int[this.numGlyphs];
        for (int g = 0; g < this.numGlyphs; g++) {
            if (g < metrics) {
                this.advance[g] = this.u16(hmtx + 4 * g);
                this.lsb[g] = this.in.getShort(hmtx + 4 * g + 2);
            } else {
                this.advance[g] = this.advance[metrics - 1];
                this.lsb[g] = this.in.getShort(hmtx + 4 * metrics + 2 * (g - metrics));
            }
        }

        this.coords = this.normalise(location);
        if (this.tables.containsKey("gvar")) {
            this.gvar = this.at("gvar");
            this.axisCount = this.u16(this.gvar + 4);
            int sharedCount = this.u16(this.gvar + 6);
            int sharedAt = this.gvar + this.in.getInt(this.gvar + 8);
            this.shared = new double[sharedCount][];
            for (int i = 0; i < sharedCount; i++) {
                this.shared[i] = this.f2dot14s(sharedAt + 2 * this.axisCount * i);
            }
            int glyphCount = this.u16(this.gvar + 12);
            boolean longOffsets = (this.u16(this.gvar + 14) & 1) != 0;
            this.variationData = this.gvar + this.in.getInt(this.gvar + 16);
            this.variationOffsets = new int[glyphCount + 1];
            for (int i = 0; i <= glyphCount; i++) {
                this.variationOffsets[i] = longOffsets ? this.in.getInt(this.gvar + 20 + 4 * i) : 2 * this.u16(this.gvar + 20 + 2 * i);
            }
        } else {
            this.gvar = -1;
            this.axisCount = this.coords.length;
            this.shared = new double[0][];
            this.variationOffsets = new int[1];
            this.variationData = 0;
        }

        this.glyphs = new byte[this.numGlyphs][];
        this.newAdvance = new int[this.numGlyphs];
        this.newLsb = new int[this.numGlyphs];
        this.boxes = new int[this.numGlyphs][];
    }

    /**
     * The static font at {@code location} (user values by axis tag, e.g. {@code wght=300}). Axes not named stay at their
     * default. Throws {@link IllegalArgumentException} for a font it can't read.
     */
    static byte[] instance(byte[] font, Map<String, Float> location) {
        try {
            VariableFontInstance instance = new VariableFontInstance(font, location);
            for (int g = 0; g < instance.numGlyphs; g++) {
                instance.glyph(g, 0);
            }
            return instance.write(location);
        } catch (IndexOutOfBoundsException | java.nio.BufferUnderflowException e) {
            throw new IllegalArgumentException("broken font", e);
        }
    }

    // --- axes ----------------------------------------------------------------------------------------------------------

    /** The normalised coordinate of each fvar axis, through avar, in F2DOT14 steps as fonts store them. */
    private double[] normalise(Map<String, Float> location) {
        int fvar = this.at("fvar");
        int axesAt = fvar + this.u16(fvar + 4);
        int axes = this.u16(fvar + 8);
        int size = this.u16(fvar + 10);
        double[] out = new double[axes];
        for (int a = 0; a < axes; a++) {
            int p = axesAt + a * size;
            String tag = new String(this.font, p, 4, StandardCharsets.ISO_8859_1);
            double min = this.in.getInt(p + 4) / 65536.0;
            double def = this.in.getInt(p + 8) / 65536.0;
            double max = this.in.getInt(p + 12) / 65536.0;
            Float wanted = location.get(tag);
            double v = wanted == null ? def : Math.max(min, Math.min(max, wanted));
            double n = v < def ? (def == min ? 0.0 : (v - def) / (def - min)) : v > def ? (max == def ? 0.0 : (v - def) / (max - def)) : 0.0;
            out[a] = f2dot14(n);
        }
        if (this.tables.containsKey("avar")) {
            int p = this.at("avar") + 8;
            for (int a = 0; a < Math.min(axes, this.u16(this.at("avar") + 6)); a++) {
                int pairs = this.u16(p);
                double[] from = new double[pairs];
                double[] to = new double[pairs];
                for (int i = 0; i < pairs; i++) {
                    from[i] = this.in.getShort(p + 2 + 4 * i) / 16384.0;
                    to[i] = this.in.getShort(p + 4 + 4 * i) / 16384.0;
                }
                out[a] = f2dot14(piecewise(out[a], from, to));
                p += 2 + 4 * pairs;
            }
        }
        return out;
    }

    /** avar's map: exact at a mapped point, linear between two, shifted past the ends (as fontTools does). */
    static double piecewise(double v, double[] from, double[] to) {
        int n = from.length;
        if (n == 0) {
            return v;
        }
        for (int i = 0; i < n; i++) {
            if (from[i] == v) {
                return to[i];
            }
        }
        if (v < from[0]) {
            return v + to[0] - from[0];
        }
        if (v > from[n - 1]) {
            return v + to[n - 1] - from[n - 1];
        }
        for (int i = 1; i < n; i++) {
            if (v < from[i]) {
                return to[i - 1] + (to[i] - to[i - 1]) * (v - from[i - 1]) / (from[i] - from[i - 1]);
            }
        }
        return v;
    }

    private static double f2dot14(double v) {
        return Math.floor(v * 16384.0 + 0.5) / 16384.0;
    }

    /** How much one tuple variation counts at {@link #coords}: OpenType's rules for peaks and intermediate regions. */
    static double scalar(double[] coords, double[] peak, double @Nullable [] start, double @Nullable [] end) {
        double scalar = 1.0;
        for (int a = 0; a < peak.length; a++) {
            double p = peak[a];
            if (p == 0.0) {
                continue;
            }
            double lower = start != null ? start[a] : Math.min(p, 0.0);
            double upper = end != null ? end[a] : Math.max(p, 0.0);
            if (lower > p || p > upper || (lower < 0.0 && upper > 0.0)) {
                continue;
            }
            double v = a < coords.length ? coords[a] : 0.0;
            if (v == p) {
                continue;
            }
            if (v <= lower || upper <= v) {
                return 0.0;
            }
            scalar *= v < p ? (v - lower) / (p - lower) : (v - upper) / (p - upper);
        }
        return scalar;
    }

    // --- glyphs --------------------------------------------------------------------------------------------------------

    private int glyphStart(int g) {
        int loca = this.at("loca");
        return this.longLoca ? this.in.getInt(loca + 4 * g) : 2 * this.u16(loca + 2 * g);
    }

    /** Instances glyph {@code g} (and the glyphs it is made of) once. */
    private void glyph(int g, int depth) {
        if (this.glyphs[g] != null) {
            return;
        }
        if (depth > 16) {
            throw new IllegalArgumentException("composite glyphs nest too deep");
        }
        int glyf = this.at("glyf");
        int start = this.glyphStart(g);
        int length = this.glyphStart(g + 1) - start;
        int p = glyf + start;

        if (length <= 0) {
            // No outline (a space): only the phantom points move.
            double[][] deltas = this.deltas(g, new int[0], new int[0], new int[0], false);
            int[] pp1 = {-this.lsb[g], 0};
            this.metrics(g, 0, pp1, deltas, 0);
            this.glyphs[g] = new byte[0];
            this.boxes[g] = null;
            return;
        }

        int contours = this.in.getShort(p);
        int oldXMin = this.in.getShort(p + 2);
        int pp1x = oldXMin - this.lsb[g];
        if (contours >= 0) {
            this.simple(g, p, contours, pp1x);
        } else {
            this.composite(g, p, pp1x, depth);
        }
    }

    private void simple(int g, int p, int contours, int pp1x) {
        int[] ends = new int[contours];
        for (int i = 0; i < contours; i++) {
            ends[i] = this.u16(p + 10 + 2 * i);
        }
        int points = contours == 0 ? 0 : ends[contours - 1] + 1;
        int q = p + 10 + 2 * contours;
        q += 2 + this.u16(q); // instructions
        int[] flags = new int[points];
        for (int i = 0; i < points; ) {
            int f = this.u8(q++);
            flags[i++] = f;
            if ((f & 0x08) != 0) {
                int repeat = this.u8(q++);
                for (int r = 0; r < repeat && i < points; r++) {
                    flags[i++] = f;
                }
            }
        }
        int[] xs = new int[points];
        int[] ys = new int[points];
        int v = 0;
        for (int i = 0; i < points; i++) {
            int f = flags[i];
            if ((f & 0x02) != 0) {
                int d = this.u8(q++);
                v += (f & 0x10) != 0 ? d : -d;
            } else if ((f & 0x10) == 0) {
                v += this.in.getShort(q);
                q += 2;
            }
            xs[i] = v;
        }
        v = 0;
        for (int i = 0; i < points; i++) {
            int f = flags[i];
            if ((f & 0x04) != 0) {
                int d = this.u8(q++);
                v += (f & 0x20) != 0 ? d : -d;
            } else if ((f & 0x20) == 0) {
                v += this.in.getShort(q);
                q += 2;
            }
            ys[i] = v;
        }

        double[][] deltas = this.deltas(g, xs, ys, ends, true);
        int xMin = Integer.MAX_VALUE, yMin = Integer.MAX_VALUE, xMax = Integer.MIN_VALUE, yMax = Integer.MIN_VALUE;
        for (int i = 0; i < points; i++) {
            xs[i] += round(deltas[0][i]);
            ys[i] += round(deltas[1][i]);
            xMin = Math.min(xMin, xs[i]);
            xMax = Math.max(xMax, xs[i]);
            yMin = Math.min(yMin, ys[i]);
            yMax = Math.max(yMax, ys[i]);
        }
        if (points == 0) {
            xMin = yMin = xMax = yMax = 0;
        }
        this.boxes[g] = new int[]{xMin, yMin, xMax, yMax};
        this.metrics(g, points, new int[]{pp1x, 0}, deltas, xMin);

        ByteArrayOutputStream out = new ByteArrayOutputStream(16 + 2 * contours + 5 * points);
        short16(out, contours);
        short16(out, xMin);
        short16(out, yMin);
        short16(out, xMax);
        short16(out, yMax);
        for (int end : ends) {
            short16(out, end);
        }
        short16(out, 0); // no instructions
        ByteArrayOutputStream xBytes = new ByteArrayOutputStream(2 * points);
        ByteArrayOutputStream yBytes = new ByteArrayOutputStream(2 * points);
        int lastX = 0, lastY = 0;
        for (int i = 0; i < points; i++) {
            int f = flags[i] & 0x01;
            if (i == 0) {
                f |= flags[0] & 0x40; // OVERLAP_SIMPLE
            }
            int dx = xs[i] - lastX;
            int dy = ys[i] - lastY;
            lastX = xs[i];
            lastY = ys[i];
            if (dx == 0) {
                f |= 0x10;
            } else if (Math.abs(dx) <= 255) {
                f |= 0x02 | (dx > 0 ? 0x10 : 0);
                xBytes.write(Math.abs(dx));
            } else {
                short16(xBytes, dx);
            }
            if (dy == 0) {
                f |= 0x20;
            } else if (Math.abs(dy) <= 255) {
                f |= 0x04 | (dy > 0 ? 0x20 : 0);
                yBytes.write(Math.abs(dy));
            } else {
                short16(yBytes, dy);
            }
            out.write(f);
        }
        out.writeBytes(xBytes.toByteArray());
        out.writeBytes(yBytes.toByteArray());
        this.glyphs[g] = out.toByteArray();
    }

    private record Component(int flags, int glyph, int arg1, int arg2, byte[] transform) {
        boolean offsets() {
            return (this.flags & 0x0002) != 0;
        }
    }

    private void composite(int g, int p, int pp1x, int depth) {
        List<Component> parts = new ArrayList<>();
        int q = p + 10;
        int flags;
        do {
            flags = this.u16(q);
            int glyph = this.u16(q + 2);
            q += 4;
            int arg1, arg2;
            if ((flags & 0x0001) != 0) {
                arg1 = (flags & 0x0002) != 0 ? this.in.getShort(q) : this.u16(q);
                arg2 = (flags & 0x0002) != 0 ? this.in.getShort(q + 2) : this.u16(q + 2);
                q += 4;
            } else {
                arg1 = (flags & 0x0002) != 0 ? this.in.get(q) : this.u8(q);
                arg2 = (flags & 0x0002) != 0 ? this.in.get(q + 1) : this.u8(q + 1);
                q += 2;
            }
            int transform = (flags & 0x0008) != 0 ? 2 : (flags & 0x0040) != 0 ? 4 : (flags & 0x0080) != 0 ? 8 : 0;
            byte[] t = new byte[transform];
            this.in.get(q, t);
            q += transform;
            parts.add(new Component(flags, glyph, arg1, arg2, t));
        } while ((flags & 0x0020) != 0);

        // A composite's "points" are its components' offsets.
        int n = parts.size();
        int[] xs = new int[n];
        int[] ys = new int[n];
        for (int i = 0; i < n; i++) {
            Component c = parts.get(i);
            if (c.offsets()) {
                xs[i] = c.arg1();
                ys[i] = c.arg2();
            }
        }
        double[][] deltas = this.deltas(g, xs, ys, new int[0], false);

        ByteArrayOutputStream out = new ByteArrayOutputStream(10 + 12 * n);
        ByteArrayOutputStream body = new ByteArrayOutputStream(12 * n);
        int xMin = Integer.MAX_VALUE, yMin = Integer.MAX_VALUE, xMax = Integer.MIN_VALUE, yMax = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            Component c = parts.get(i);
            int f = c.flags() & ~0x0100; // no instructions
            int dx = c.arg1(), dy = c.arg2();
            if (c.offsets()) {
                dx += round(deltas[0][i]);
                dy += round(deltas[1][i]);
                f |= 0x0001;
            }
            short16(body, f);
            short16(body, c.glyph());
            if ((f & 0x0001) != 0) {
                short16(body, dx);
                short16(body, dy);
            } else {
                body.write(dx);
                body.write(dy);
            }
            body.writeBytes(c.transform());

            if (c.glyph() < this.numGlyphs) {
                this.glyph(c.glyph(), depth + 1);
                int[] box = this.boxes[c.glyph()];
                if (box != null) {
                    int ox = c.offsets() ? dx : 0, oy = c.offsets() ? dy : 0;
                    double[] m = matrix(c);
                    for (int corner = 0; corner < 4; corner++) {
                        int cx = box[(corner & 1) == 0 ? 0 : 2];
                        int cy = box[(corner & 2) == 0 ? 1 : 3];
                        int tx = (int) Math.round(m[0] * cx + m[2] * cy) + ox;
                        int ty = (int) Math.round(m[1] * cx + m[3] * cy) + oy;
                        xMin = Math.min(xMin, tx);
                        xMax = Math.max(xMax, tx);
                        yMin = Math.min(yMin, ty);
                        yMax = Math.max(yMax, ty);
                    }
                }
            }
        }
        if (xMin > xMax) {
            xMin = yMin = xMax = yMax = 0;
        }
        this.boxes[g] = new int[]{xMin, yMin, xMax, yMax};
        this.metrics(g, n, new int[]{pp1x, 0}, deltas, xMin);
        short16(out, -1);
        short16(out, xMin);
        short16(out, yMin);
        short16(out, xMax);
        short16(out, yMax);
        out.writeBytes(body.toByteArray());
        this.glyphs[g] = out.toByteArray();
    }

    /** A component's 2x2 transform {xx, xy, yx, yy}. */
    private static double[] matrix(Component c) {
        ByteBuffer t = ByteBuffer.wrap(c.transform()).order(ByteOrder.BIG_ENDIAN);
        return switch (c.transform().length) {
            case 2 -> {
                double s = t.getShort(0) / 16384.0;
                yield new double[]{s, 0, 0, s};
            }
            case 4 -> new double[]{t.getShort(0) / 16384.0, 0, 0, t.getShort(2) / 16384.0};
            case 8 -> new double[]{t.getShort(0) / 16384.0, t.getShort(2) / 16384.0, t.getShort(4) / 16384.0, t.getShort(6) / 16384.0};
            default -> new double[]{1, 0, 0, 1};
        };
    }

    /** The new advance and left side bearing from the phantom points: pp1 at {@code pp1}, pp2 an advance to its right. */
    private void metrics(int g, int points, int[] pp1, double[][] deltas, int xMin) {
        int left = pp1[0] + round(deltas[0][points]);
        int right = pp1[0] + this.advance[g] + round(deltas[0][points + 1]);
        this.newAdvance[g] = Math.max(0, right - left);
        this.newLsb[g] = xMin - left;
    }

    /**
     * The summed deltas {x[], y[]} for glyph {@code g}'s {@code xs.length} points and its 4 phantom points. Untouched
     * outline points of a simple glyph get inferred deltas (IUP); a composite's untouched components and phantom points
     * get none.
     */
    private double[][] deltas(int g, int[] xs, int[] ys, int[] ends, boolean simple) {
        int points = xs.length;
        int total = points + 4;
        double[][] sum = {new double[total], new double[total]};
        if (this.gvar < 0 || g + 1 >= this.variationOffsets.length) {
            return sum;
        }
        int start = this.variationData + this.variationOffsets[g];
        int end = this.variationData + this.variationOffsets[g + 1];
        if (end <= start) {
            return sum;
        }

        int header = this.u16(start);
        int count = header & 0x0FFF;
        int data = start + this.u16(start + 2);
        int h = start + 4;
        int @Nullable [] sharedPoints = null;
        boolean sharedAll = true;
        if ((header & 0x8000) != 0) {
            int[] read = new int[1];
            sharedPoints = this.points(data, read);
            sharedAll = sharedPoints == null;
            data = read[0];
        }

        for (int t = 0; t < count; t++) {
            int size = this.u16(h);
            int index = this.u16(h + 2);
            h += 4;
            double[] peak;
            if ((index & 0x8000) != 0) {
                peak = this.f2dot14s(h);
                h += 2 * this.axisCount;
            } else {
                peak = this.shared[index & 0x0FFF];
            }
            double[] lower = null, upper = null;
            if ((index & 0x4000) != 0) {
                lower = this.f2dot14s(h);
                h += 2 * this.axisCount;
                upper = this.f2dot14s(h);
                h += 2 * this.axisCount;
            }
            int tuple = data;
            data += size;
            double s = scalar(this.coords, peak, lower, upper);
            if (s == 0.0) {
                continue;
            }

            int q = tuple;
            int @Nullable [] numbers = sharedPoints;
            boolean all = sharedAll && (header & 0x8000) != 0;
            if ((index & 0x2000) != 0) {
                int[] read = new int[1];
                numbers = this.points(q, read);
                all = numbers == null;
                q = read[0];
            } else if ((header & 0x8000) == 0) {
                all = true;
            }
            int n = all ? total : numbers.length;
            int[] dx = new int[n];
            int[] dy = new int[n];
            q = this.unpackDeltas(q, dx);
            this.unpackDeltas(q, dy);

            if (all) {
                for (int i = 0; i < total; i++) {
                    sum[0][i] += s * dx[i];
                    sum[1][i] += s * dy[i];
                }
                continue;
            }
            double[] tx = new double[total];
            double[] ty = new double[total];
            boolean[] touched = new boolean[total];
            for (int i = 0; i < n; i++) {
                int point = numbers[i];
                if (point < total) {
                    tx[point] = dx[i];
                    ty[point] = dy[i];
                    touched[point] = true;
                }
            }
            if (simple) {
                int from = 0;
                for (int contourEnd : ends) {
                    iup(xs, tx, touched, from, contourEnd);
                    iup(ys, ty, touched, from, contourEnd);
                    from = contourEnd + 1;
                }
            }
            for (int i = 0; i < total; i++) {
                sum[0][i] += s * tx[i];
                sum[1][i] += s * ty[i];
            }
        }
        return sum;
    }

    /**
     * Fills in the deltas of the untouched points of one contour (points {@code from..to}), in one coordinate: between
     * two touched neighbours, linear when the point lies between them, else the nearer one's delta (OpenType's IUP).
     */
    static void iup(int[] coords, double[] deltas, boolean[] touched, int from, int to) {
        int first = -1;
        for (int i = from; i <= to; i++) {
            if (touched[i]) {
                first = i;
                break;
            }
        }
        if (first < 0) {
            return; // nothing touched: no deltas
        }
        int n = to - from + 1;
        int previous = first;
        for (int step = 1; step <= n; step++) {
            int i = from + (first - from + step) % n;
            if (!touched[i]) {
                continue;
            }
            // Points strictly between previous and i (wrapping round the contour).
            for (int k = from + (previous - from + 1) % n; k != i; k = from + (k - from + 1) % n) {
                deltas[k] = interpolate(coords[k], coords[previous], deltas[previous], coords[i], deltas[i]);
            }
            previous = i;
        }
    }

    private static double interpolate(int x, int x1, double d1, int x2, double d2) {
        if (x1 == x2) {
            return d1 == d2 ? d1 : 0.0;
        }
        if (x1 > x2) {
            int tx = x1;
            x1 = x2;
            x2 = tx;
            double td = d1;
            d1 = d2;
            d2 = td;
        }
        if (x <= x1) {
            return d1;
        }
        if (x >= x2) {
            return d2;
        }
        return d1 + (x - x1) * (d2 - d1) / (x2 - x1);
    }

    /** Packed point numbers at {@code p}: null for "all points". {@code next[0]} is where the data after them starts. */
    private int @Nullable [] points(int p, int[] next) {
        int count = this.u8(p++);
        if ((count & 0x80) != 0) {
            count = ((count & 0x7F) << 8) | this.u8(p++);
        }
        if (count == 0) {
            next[0] = p;
            return null;
        }
        int[] out = new int[count];
        int i = 0;
        int last = 0;
        while (i < count) {
            int control = this.u8(p++);
            int run = (control & 0x7F) + 1;
            boolean words = (control & 0x80) != 0;
            for (int r = 0; r < run && i < count; r++) {
                last += words ? this.u16(p) : this.u8(p);
                p += words ? 2 : 1;
                out[i++] = last;
            }
        }
        next[0] = p;
        return out;
    }

    /** Fills {@code out} from packed deltas at {@code p}; returns where they end. */
    private int unpackDeltas(int p, int[] out) {
        int i = 0;
        while (i < out.length) {
            int control = this.u8(p++);
            int run = (control & 0x3F) + 1;
            int kind = control & 0xC0;
            for (int r = 0; r < run && i < out.length; r++) {
                switch (kind) {
                    case 0x80 -> out[i++] = 0;
                    case 0x40 -> {
                        out[i++] = this.in.getShort(p);
                        p += 2;
                    }
                    case 0xC0 -> {
                        out[i++] = this.in.getInt(p);
                        p += 4;
                    }
                    default -> out[i++] = this.in.get(p++);
                }
            }
        }
        return p;
    }

    // --- writing -------------------------------------------------------------------------------------------------------

    private byte[] write(Map<String, Float> location) {
        Map<String, byte[]> out = new TreeMap<>();
        for (Map.Entry<String, int[]> table : this.tables.entrySet()) {
            if (!DROP.contains(table.getKey())) {
                int[] at = table.getValue();
                byte[] copy = new byte[at[1]];
                this.in.get(at[0], copy);
                out.put(table.getKey(), copy);
            }
        }

        ByteArrayOutputStream glyf = new ByteArrayOutputStream(this.at("glyf") > 0 ? this.tables.get("glyf")[1] : 1 << 16);
        ByteBuffer loca = ByteBuffer.allocate(4 * (this.numGlyphs + 1)).order(ByteOrder.BIG_ENDIAN);
        for (int g = 0; g < this.numGlyphs; g++) {
            loca.putInt(glyf.size());
            glyf.writeBytes(this.glyphs[g]);
            while (glyf.size() % 4 != 0) {
                glyf.write(0);
            }
        }
        loca.putInt(glyf.size());
        out.put("glyf", glyf.toByteArray());
        out.put("loca", loca.array());

        ByteBuffer hmtx = ByteBuffer.allocate(4 * this.numGlyphs).order(ByteOrder.BIG_ENDIAN);
        int widest = 0;
        for (int g = 0; g < this.numGlyphs; g++) {
            hmtx.putShort((short) this.newAdvance[g]);
            hmtx.putShort((short) this.newLsb[g]);
            widest = Math.max(widest, this.newAdvance[g]);
        }
        out.put("hmtx", hmtx.array());
        ByteBuffer hhea = ByteBuffer.wrap(out.get("hhea")).order(ByteOrder.BIG_ENDIAN);
        hhea.putShort(10, (short) widest);
        hhea.putShort(34, (short) this.numGlyphs);

        ByteBuffer head = ByteBuffer.wrap(out.get("head")).order(ByteOrder.BIG_ENDIAN);
        head.putInt(8, 0);
        head.putShort(50, (short) 1);
        Float weight = location.get("wght");
        if (weight != null && out.containsKey("OS/2")) {
            ByteBuffer.wrap(out.get("OS/2")).order(ByteOrder.BIG_ENDIAN).putShort(4, (short) Math.round(weight));
        }

        int count = out.size();
        int entrySelector = 31 - Integer.numberOfLeadingZeros(count);
        int searchRange = 16 << entrySelector;
        int offset = 12 + 16 * count;
        ByteBuffer file = ByteBuffer.allocate(offset + out.values().stream().mapToInt(b -> (b.length + 3) & ~3).sum()).order(ByteOrder.BIG_ENDIAN);
        file.putInt(0x00010000);
        file.putShort((short) count);
        file.putShort((short) searchRange);
        file.putShort((short) entrySelector);
        file.putShort((short) (count * 16 - searchRange));
        int headAt = 0;
        for (Map.Entry<String, byte[]> table : out.entrySet()) {
            byte[] data = table.getValue();
            file.put(table.getKey().getBytes(StandardCharsets.ISO_8859_1));
            file.putInt(checksum(data));
            file.putInt(offset);
            file.putInt(data.length);
            if (table.getKey().equals("head")) {
                headAt = offset;
            }
            offset += (data.length + 3) & ~3;
        }
        for (byte[] data : out.values()) {
            file.put(data);
            for (int pad = data.length; pad % 4 != 0; pad++) {
                file.put((byte) 0);
            }
        }
        byte[] bytes = file.array();
        file.putInt(headAt + 8, (int) (0xB1B0AFBAL - (checksum(bytes) & 0xFFFFFFFFL)));
        return bytes;
    }

    private static int checksum(byte[] data) {
        int sum = 0;
        for (int i = 0; i < data.length; i += 4) {
            int word = 0;
            for (int k = 0; k < 4; k++) {
                word = (word << 8) | (i + k < data.length ? data[i + k] & 0xFF : 0);
            }
            sum += word;
        }
        return sum;
    }

    // --- reading -------------------------------------------------------------------------------------------------------

    private int at(String tag) {
        int[] table = this.tables.get(tag);
        return table == null ? -1 : table[0];
    }

    private int u8(int p) {
        return this.font[p] & 0xFF;
    }

    private int u16(int p) {
        return this.in.getShort(p) & 0xFFFF;
    }

    private double[] f2dot14s(int p) {
        double[] out = new double[this.axisCount];
        for (int a = 0; a < this.axisCount; a++) {
            out[a] = this.in.getShort(p + 2 * a) / 16384.0;
        }
        return out;
    }

    private static int round(double v) {
        return (int) Math.floor(v + 0.5);
    }

    private static void short16(ByteArrayOutputStream out, int v) {
        out.write((v >> 8) & 0xFF);
        out.write(v & 0xFF);
    }
}
