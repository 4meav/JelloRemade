package com.mentalfrostbyte.jello.ui6.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * A small retained layout tree: rows and columns with gap, padding, alignment and fixed, fill or fit sizes. Build the tree
 * (or keep it between frames), call {@link #layout} with the available rectangle, then read each node's {@link #x()},
 * {@link #y()}, {@link #w()}, {@link #h()} (logical units, absolute) and draw.
 *
 * <p>A node's <b>main axis</b> is its direction (row: x, column: y); the other is the <b>cross axis</b>.
 * <ul>
 *     <li>{@link Size#fixed}: exactly that many units.</li>
 *     <li>{@link Size#fit}: as big as the content (a leaf's {@link #content}, or its children plus gap and padding).</li>
 *     <li>{@link Size#fill}: on the main axis, a share of the space left over after fixed and fit children, by weight;
 *     on the cross axis, the whole cross size of the parent.</li>
 * </ul>
 * Children on the cross axis are placed by {@link Align}; leftover main-axis space (when nothing fills) by {@link Justify}.
 */
public final class Ui6Node {
    public enum Direction { ROW, COLUMN }

    /** Cross-axis placement of a child. {@code STRETCH} ignores the child's own cross size. */
    public enum Align { START, CENTER, END, STRETCH }

    /** Main-axis placement of the children when there is space left over. */
    public enum Justify { START, CENTER, END, SPACE_BETWEEN }

    /** A width or height. */
    public record Size(Kind kind, float value) {
        public enum Kind { FIXED, FILL, FIT }

        public static Size fixed(float units) {
            return new Size(Kind.FIXED, units);
        }

        public static Size fit() {
            return new Size(Kind.FIT, 0.0F);
        }

        public static Size fill() {
            return new Size(Kind.FILL, 1.0F);
        }

        /** Fill with a weight: a child with weight 2 gets twice the space of a weight 1 sibling. */
        public static Size fill(float weight) {
            return new Size(Kind.FILL, weight);
        }
    }

    private final Direction direction;
    private final List<Ui6Node> children = new ArrayList<>();
    private Size width = Size.fit();
    private Size height = Size.fit();
    private float gap;
    private float padLeft;
    private float padTop;
    private float padRight;
    private float padBottom;
    private Align align = Align.START;
    private Justify justify = Justify.START;
    private float contentWidth;
    private float contentHeight;
    private Object tag;

    private float x;
    private float y;
    private float w;
    private float h;

    public Ui6Node(Direction direction) {
        this.direction = direction;
    }

    public static Ui6Node row() {
        return new Ui6Node(Direction.ROW);
    }

    public static Ui6Node column() {
        return new Ui6Node(Direction.COLUMN);
    }

    /** A leaf of the given content size (a text line, an image). */
    public static Ui6Node leaf(float contentWidth, float contentHeight) {
        return new Ui6Node(Direction.ROW).content(contentWidth, contentHeight);
    }

    // ------------------------------------------------------------------------------------------------ building

    public Ui6Node add(Ui6Node child) {
        this.children.add(child);
        return this;
    }

    public Ui6Node width(Size size) {
        this.width = size;
        return this;
    }

    public Ui6Node height(Size size) {
        this.height = size;
        return this;
    }

    public Ui6Node size(Size w, Size h) {
        this.width = w;
        this.height = h;
        return this;
    }

    public Ui6Node fixed(float w, float h) {
        return this.size(Size.fixed(w), Size.fixed(h));
    }

    public Ui6Node gap(float gap) {
        this.gap = gap;
        return this;
    }

    public Ui6Node padding(float all) {
        return this.padding(all, all, all, all);
    }

    public Ui6Node padding(float horizontal, float vertical) {
        return this.padding(horizontal, vertical, horizontal, vertical);
    }

    public Ui6Node padding(float left, float top, float right, float bottom) {
        this.padLeft = left;
        this.padTop = top;
        this.padRight = right;
        this.padBottom = bottom;
        return this;
    }

    public Ui6Node align(Align align) {
        this.align = align;
        return this;
    }

    public Ui6Node justify(Justify justify) {
        this.justify = justify;
        return this;
    }

    /** The intrinsic size of a leaf (what {@link Size#fit} resolves to when there are no children). */
    public Ui6Node content(float w, float h) {
        this.contentWidth = w;
        this.contentHeight = h;
        return this;
    }

    /** Any object to find this node by (an id, a label). */
    public Ui6Node tag(Object tag) {
        this.tag = tag;
        return this;
    }

    public Object tag() {
        return this.tag;
    }

    public List<Ui6Node> children() {
        return this.children;
    }

    // ------------------------------------------------------------------------------------------------ result

    public float x() {
        return this.x;
    }

    public float y() {
        return this.y;
    }

    public float w() {
        return this.w;
    }

    public float h() {
        return this.h;
    }

    /** The rectangle inside the padding. */
    public float innerX() {
        return this.x + this.padLeft;
    }

    public float innerY() {
        return this.y + this.padTop;
    }

    public float innerW() {
        return Math.max(0.0F, this.w - this.padLeft - this.padRight);
    }

    public float innerH() {
        return Math.max(0.0F, this.h - this.padTop - this.padBottom);
    }

    // ------------------------------------------------------------------------------------------------ layout

    /** Lays the tree out in the rectangle (x, y, w, h); a fit root is shrunk to its content, a fill root takes the space. */
    public void layout(float x, float y, float availW, float availH) {
        float fw = this.resolve(this.width, this.preferredWidth(), availW);
        float fh = this.resolve(this.height, this.preferredHeight(), availH);
        this.arrange(x, y, fw, fh);
    }

    private static float resolve(Size size, float preferred, float available) {
        return switch (size.kind()) {
            case FIXED -> size.value();
            case FIT -> preferred;
            case FILL -> available;
        };
    }

    private boolean isRow() {
        return this.direction == Direction.ROW;
    }

    /** Width this node wants: fixed, or its content (fill counts as content here, for a fit parent). */
    private float preferredWidth() {
        if (this.width.kind() == Size.Kind.FIXED) {
            return this.width.value();
        }

        return this.intrinsicWidth();
    }

    private float preferredHeight() {
        if (this.height.kind() == Size.Kind.FIXED) {
            return this.height.value();
        }

        return this.intrinsicHeight();
    }

    private float intrinsicWidth() {
        float pad = this.padLeft + this.padRight;
        if (this.children.isEmpty()) {
            return this.contentWidth + pad;
        }

        float total = 0.0F;
        for (Ui6Node child : this.children) {
            float cw = child.preferredWidth();
            total = this.isRow() ? total + cw : Math.max(total, cw);
        }

        if (this.isRow()) {
            total += this.gap * (this.children.size() - 1);
        }

        return total + pad;
    }

    private float intrinsicHeight() {
        float pad = this.padTop + this.padBottom;
        if (this.children.isEmpty()) {
            return this.contentHeight + pad;
        }

        float total = 0.0F;
        for (Ui6Node child : this.children) {
            float ch = child.preferredHeight();
            total = this.isRow() ? Math.max(total, ch) : total + ch;
        }

        if (!this.isRow()) {
            total += this.gap * (this.children.size() - 1);
        }

        return total + pad;
    }

    private void arrange(float x, float y, float w, float h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        int n = this.children.size();
        if (n == 0) {
            return;
        }

        boolean row = this.isRow();
        float mainSize = row ? this.innerW() : this.innerH();
        float crossSize = row ? this.innerH() : this.innerW();
        float mainStart = row ? this.innerX() : this.innerY();
        float crossStart = row ? this.innerY() : this.innerX();

        // Main sizes: fixed and fit are known, fill shares what is left.
        float[] main = new float[n];
        float used = this.gap * (n - 1);
        float weights = 0.0F;
        for (int i = 0; i < n; i++) {
            Ui6Node child = this.children.get(i);
            Size size = row ? child.width : child.height;
            if (size.kind() == Size.Kind.FILL) {
                weights += Math.max(0.0F, size.value());
            } else {
                main[i] = row ? child.preferredWidth() : child.preferredHeight();
                used += main[i];
            }
        }

        float free = Math.max(0.0F, mainSize - used);
        if (weights > 0.0F) {
            for (int i = 0; i < n; i++) {
                Ui6Node child = this.children.get(i);
                Size size = row ? child.width : child.height;
                if (size.kind() == Size.Kind.FILL) {
                    main[i] = free * Math.max(0.0F, size.value()) / weights;
                }
            }

            free = 0.0F;
        }

        float cursor = mainStart;
        float spacing = this.gap;
        switch (this.justify) {
            case CENTER -> cursor += free * 0.5F;
            case END -> cursor += free;
            case SPACE_BETWEEN -> {
                if (n > 1) {
                    spacing += free / (n - 1);
                }
            }
            case START -> {
            }
        }

        for (int i = 0; i < n; i++) {
            Ui6Node child = this.children.get(i);
            Size crossSpec = row ? child.height : child.width;
            float childCross;
            if (this.align == Align.STRETCH || crossSpec.kind() == Size.Kind.FILL) {
                childCross = crossSize;
            } else {
                childCross = row ? child.preferredHeight() : child.preferredWidth();
            }

            float crossOffset = switch (this.align) {
                case CENTER -> (crossSize - childCross) * 0.5F;
                case END -> crossSize - childCross;
                case START, STRETCH -> 0.0F;
            };
            if (row) {
                child.arrange(cursor, crossStart + crossOffset, main[i], childCross);
            } else {
                child.arrange(crossStart + crossOffset, cursor, childCross, main[i]);
            }

            cursor += main[i] + spacing;
        }
    }
}
