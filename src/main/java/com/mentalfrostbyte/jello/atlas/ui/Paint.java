package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.render.Mesh;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

/**
 * Drawing in the Atlas boards' own pixels (1280×720 design space) over {@link Ui6Canvas}, plus free-form meshes. The
 * space grows with wider or taller windows: {@link #width} and {@link #height} are the window in board pixels.
 */
public final class Paint implements AutoCloseable {
    public static final float DESIGN_W = 1280;
    public static final float DESIGN_H = 720;

    /** An image drawn as it is (a texture tint, not a style colour). */
    private static final int UNTINTED = 0xFFFFFFFF;

    /** Weights the boards use. */
    public enum Weight {
        LIGHT("body"), MEDIUM("bodyMedium"), BOLD("title");

        private final String key;

        Weight(String key) {
            this.key = key;
        }

        Ui6Font font() {
            return Ui6Font.get(this.key);
        }
    }

    private record State(float tx, float ty, float scale, float alpha, @Nullable ScreenRectangle scissor,
                         float @Nullable [] clip) {
    }

    private final GuiGraphicsExtractor graphics;
    private final Ui6Canvas canvas;
    /** Logical units per board pixel. */
    private final float k;
    /** GUI units per logical unit. */
    private final float guiX;
    private final float guiY;
    public final float width;
    public final float height;
    private final Deque<State> stack = new ArrayDeque<>();
    private float tx;
    private float ty;
    private float scale = 1;
    private float alpha = 1;
    private @Nullable ScreenRectangle scissor;
    /** The clip in board pixels of the untransformed window: left, top, right, bottom. */
    private float @Nullable [] clip;

    public Paint(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
        this.canvas = new Ui6Canvas(graphics);
        this.k = factor();
        this.width = this.canvas.rootWidth() / this.k;
        this.height = this.canvas.rootHeight() / this.k;
        Window window = Minecraft.getInstance().getWindow();
        float unit = this.canvas.unit();
        this.guiX = unit * window.getGuiScaledWidth() / Math.max(1, window.getWidth());
        this.guiY = unit * window.getGuiScaledHeight() / Math.max(1, window.getHeight());
    }

    /** Logical units per board pixel: the design space fits the window. */
    public static float factor() {
        float unit = Ui6Scale.get();
        float w = Ui6Scale.framebufferWidth() / unit;
        float h = Ui6Scale.framebufferHeight() / unit;
        return Math.max(0.2F, Math.min(w / DESIGN_W, h / DESIGN_H));
    }

    public static float mouseX() {
        return Ui6Scale.mouseX() / factor();
    }

    public static float mouseY() {
        return Ui6Scale.mouseY() / factor();
    }

    /** Framebuffer pixels per board pixel, under the current transform. */
    public float pixels() {
        return this.k * this.canvas.unit() * this.scale;
    }

    // ------------------------------------------------------------------------------------------------ state

    public void push() {
        this.stack.push(new State(this.tx, this.ty, this.scale, this.alpha, this.scissor, this.clip));
        this.canvas.push();
    }

    public void pop() {
        State state = this.stack.pop();
        this.tx = state.tx();
        this.ty = state.ty();
        this.scale = state.scale();
        this.alpha = state.alpha();
        this.scissor = state.scissor();
        this.clip = state.clip();
        this.canvas.pop();
    }

    public void translate(float dx, float dy) {
        this.tx += dx * this.scale;
        this.ty += dy * this.scale;
        this.canvas.translate(dx * this.k, dy * this.k);
    }

    public void scaleAbout(float s, float cx, float cy) {
        this.tx += cx * this.scale * (1 - s);
        this.ty += cy * this.scale * (1 - s);
        this.scale *= s;
        this.canvas.scaleAbout(s, cx * this.k, cy * this.k);
    }

    public void alpha(float a) {
        this.alpha *= Math.max(0, Math.min(1, a));
        this.canvas.opacity(a);
    }

    public void clip(float x, float y, float w, float h) {
        this.canvas.clip(x * this.k, y * this.k, w * this.k, h * this.k);
        float[] next = {x * this.scale + this.tx, y * this.scale + this.ty,
                (x + w) * this.scale + this.tx, (y + h) * this.scale + this.ty};
        if (this.clip != null) {
            next = new float[] {Math.max(next[0], this.clip[0]), Math.max(next[1], this.clip[1]),
                    Math.min(next[2], this.clip[2]), Math.min(next[3], this.clip[3])};
        }
        this.clip = next;
        int x0 = (int) Math.floor(this.guiX(x));
        int y0 = (int) Math.floor(this.guiY(y));
        ScreenRectangle rect = new ScreenRectangle(x0, y0, Math.max(0, (int) Math.ceil(this.guiX(x + w)) - x0),
                Math.max(0, (int) Math.ceil(this.guiY(y + h)) - y0));
        if (this.scissor != null) {
            ScreenRectangle inner = this.scissor.intersection(rect);
            rect = inner == null ? new ScreenRectangle(x0, y0, 0, 0) : inner;
        }
        this.scissor = rect;
    }

    /**
     * Draws widgets of the UI 6 kit in this painter's space, with its transform, opacity and clip, and in paint order.
     * The kit's context must have been begun with a density of {@link #factor()}.
     */
    public <T> T kit(Ui6Context ui, Supplier<T> draw) {
        this.canvas.end(); // what has been painted so far stays underneath
        Ui6Canvas c = ui.canvas();
        c.push();
        if (this.clip != null) {
            c.clip(this.clip[0], this.clip[1], Math.max(0, this.clip[2] - this.clip[0]), Math.max(0, this.clip[3] - this.clip[1]));
            ui.input.pushClip((this.clip[0] - this.tx) / this.scale, (this.clip[1] - this.ty) / this.scale,
                    Math.max(0, this.clip[2] - this.clip[0]) / this.scale, Math.max(0, this.clip[3] - this.clip[1]) / this.scale);
        }
        c.translate(this.tx, this.ty);
        c.scaleAbout(this.scale, 0, 0);
        c.opacity(this.alpha);
        T out = draw.get();
        if (this.clip != null) {
            ui.input.popClip();
        }
        c.pop();
        c.end();
        return out;
    }

    /** The GUI-unit x of a board x, for meshes. */
    public float guiX(float x) {
        return (x * this.scale + this.tx) * this.k * this.guiX;
    }

    public float guiY(float y) {
        return (y * this.scale + this.ty) * this.k * this.guiY;
    }

    /** {@code color} with the current opacity, for mesh vertices. */
    public int tint(int color) {
        return this.alpha >= 1 ? color : Ui6Color.mulAlpha(color, this.alpha);
    }

    /** Submits a mesh in drawing order. */
    public void mesh(Mesh mesh) {
        GuiElementRenderState element = mesh.element(this.scissor);
        if (element != null) {
            this.canvas.end();
            this.graphics.guiRenderState.addGuiElement(element);
        }
    }

    // ------------------------------------------------------------------------------------------------ shapes

    public void rect(float x, float y, float w, float h, int color) {
        this.canvas.rect(x * this.k, y * this.k, w * this.k, h * this.k, color);
    }

    public void round(float x, float y, float w, float h, float r, int color) {
        this.canvas.roundRect(x * this.k, y * this.k, w * this.k, h * this.k, Style.corner(w, h, r) * this.k, color);
    }

    public void round(float x, float y, float w, float h, float r, int fill, float border, int borderColor) {
        this.canvas.roundRect(x * this.k, y * this.k, w * this.k, h * this.k, Style.corner(w, h, r) * this.k, fill,
                border * this.k, borderColor);
    }

    public void circle(float cx, float cy, float r, int color) {
        this.canvas.circle(cx * this.k, cy * this.k, r * this.k, color);
    }

    public void ring(float cx, float cy, float r, float width, int color) {
        this.canvas.ring(cx * this.k, cy * this.k, r * this.k, width * this.k, color);
    }

    public void line(float x0, float y0, float x1, float y1, float width, int color) {
        this.canvas.line(x0 * this.k, y0 * this.k, x1 * this.k, y1 * this.k, width * this.k, color);
    }

    /** The style's drop shadow for something floating this high. */
    public void shadow(float x, float y, float w, float h, float r, Style.Elevation elevation) {
        ShadowStyle shadow = Style.shadow(elevation);
        this.canvas.shadow(x * this.k, y * this.k, w * this.k, h * this.k, Style.corner(w, h, r) * this.k,
                new ShadowStyle(shadow.dx() * this.k, shadow.dy() * this.k, shadow.blur() * this.k, shadow.spread() * this.k,
                        shadow.color()));
    }

    /** A sheet of the style's glass over the blurred world. */
    public void glass(float x, float y, float w, float h, float r, GlassStyle style) {
        this.canvas.glass(x * this.k, y * this.k, w * this.k, h * this.k, r * this.k, style);
    }

    /** A rectangle shaded from {@code top} to {@code bottom}. */
    public void gradient(float x, float y, float w, float h, int top, int bottom) {
        Mesh mesh = new Mesh();
        int t = this.tint(top);
        int b = this.tint(bottom);
        mesh.quad(this.guiX(x), this.guiY(y), t, this.guiX(x), this.guiY(y + h), b,
                this.guiX(x + w), this.guiY(y + h), b, this.guiX(x + w), this.guiY(y), t);
        this.mesh(mesh);
    }

    /** A horizontal gradient. */
    public void gradientAcross(float x, float y, float w, float h, int left, int right) {
        Mesh mesh = new Mesh();
        int l = this.tint(left);
        int r = this.tint(right);
        mesh.quad(this.guiX(x), this.guiY(y), l, this.guiX(x), this.guiY(y + h), l,
                this.guiX(x + w), this.guiY(y + h), r, this.guiX(x + w), this.guiY(y), r);
        this.mesh(mesh);
    }

    /** A soft-edged radial glow: {@code inner} at the centre to transparent at {@code r}. */
    public void glow(float cx, float cy, float rx, float ry, int inner, int outer) {
        Mesh mesh = new Mesh();
        int in = this.tint(inner);
        int out = this.tint(outer);
        int steps = 40;
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            double b = Math.PI * 2 * (i + 1) / steps;
            mesh.triangle(this.guiX(cx), this.guiY(cy), in,
                    this.guiX(cx + (float) Math.cos(a) * rx), this.guiY(cy + (float) Math.sin(a) * ry), out,
                    this.guiX(cx + (float) Math.cos(b) * rx), this.guiY(cy + (float) Math.sin(b) * ry), out);
        }
        this.mesh(mesh);
    }

    /** A filled triangle. */
    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        Mesh mesh = new Mesh();
        int c = this.tint(color);
        mesh.triangle(this.guiX(x0), this.guiY(y0), c, this.guiX(x1), this.guiY(y1), c, this.guiX(x2), this.guiY(y2), c);
        this.mesh(mesh);
    }

    /**
     * A polyline {@code width} wide with round joins and anti-aliased edges; {@code dash} on / off lengths in board px,
     * or solid when {@code dash <= 0}.
     */
    public void polyline(float[] xs, float[] ys, int n, float width, int color, float dash, float gap) {
        if (n < 2) {
            return;
        }
        Mesh mesh = new Mesh();
        int c = this.tint(color);
        float feather = 0.9F / this.pixels();
        float half = Math.max(0.05F, width / 2 - feather / 2);
        float travelled = 0;
        for (int i = 0; i + 1 < n; i++) {
            float ax = xs[i];
            float ay = ys[i];
            float dx = xs[i + 1] - ax;
            float dy = ys[i + 1] - ay;
            float length = (float) Math.hypot(dx, dy);
            if (length < 1.0E-3F) {
                continue;
            }
            float ux = dx / length;
            float uy = dy / length;
            if (dash <= 0) {
                this.segment(mesh, ax, ay, ax + dx, ay + dy, -uy, ux, half, feather, c);
                this.dot(mesh, ax, ay, half, feather, c);
                this.dot(mesh, ax + dx, ay + dy, half, feather, c);
            } else {
                float at = 0;
                while (at < length) {
                    float phase = (travelled + at) % (dash + gap);
                    if (phase < dash) {
                        float end = Math.min(length, at + dash - phase);
                        this.segment(mesh, ax + ux * at, ay + uy * at, ax + ux * end, ay + uy * end, -uy, ux, half, feather, c);
                        this.dot(mesh, ax + ux * at, ay + uy * at, half, feather, c);
                        this.dot(mesh, ax + ux * end, ay + uy * end, half, feather, c);
                        at = end + 0.001F;
                    } else {
                        at += dash + gap - phase + 0.001F;
                    }
                }
            }
            travelled += length;
        }
        this.mesh(mesh);
    }

    private void segment(Mesh mesh, float ax, float ay, float bx, float by, float nx, float ny, float half, float feather, int color) {
        int clear = color & 0xFFFFFF;
        float o = half + feather;
        this.strip(mesh, ax + nx * half, ay + ny * half, bx + nx * half, by + ny * half,
                bx - nx * half, by - ny * half, ax - nx * half, ay - ny * half, color, color);
        this.strip(mesh, ax + nx * o, ay + ny * o, bx + nx * o, by + ny * o,
                bx + nx * half, by + ny * half, ax + nx * half, ay + ny * half, clear, color);
        this.strip(mesh, ax - nx * half, ay - ny * half, bx - nx * half, by - ny * half,
                bx - nx * o, by - ny * o, ax - nx * o, ay - ny * o, color, clear);
    }

    private void strip(Mesh mesh, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int c01, int c23) {
        mesh.quad(this.guiX(x0), this.guiY(y0), c01, this.guiX(x1), this.guiY(y1), c01,
                this.guiX(x2), this.guiY(y2), c23, this.guiX(x3), this.guiY(y3), c23);
    }

    private void dot(Mesh mesh, float cx, float cy, float r, float feather, int color) {
        int clear = color & 0xFFFFFF;
        int steps = 10;
        for (int i = 0; i < steps; i++) {
            float a = (float) (Math.PI * 2 * i / steps);
            float b = (float) (Math.PI * 2 * (i + 1) / steps);
            float cosA = (float) Math.cos(a);
            float sinA = (float) Math.sin(a);
            float cosB = (float) Math.cos(b);
            float sinB = (float) Math.sin(b);
            mesh.triangle(this.guiX(cx), this.guiY(cy), color, this.guiX(cx + cosA * r), this.guiY(cy + sinA * r), color,
                    this.guiX(cx + cosB * r), this.guiY(cy + sinB * r), color);
            this.strip(mesh, cx + cosA * r, cy + sinA * r, cx + cosB * r, cy + sinB * r,
                    cx + cosB * (r + feather), cy + sinB * (r + feather), cx + cosA * (r + feather), cy + sinA * (r + feather),
                    color, clear);
        }
    }

    /** A filled convex polygon. */
    public void polygon(float[] xs, float[] ys, int n, int color) {
        Mesh mesh = new Mesh();
        int c = this.tint(color);
        for (int i = 1; i + 1 < n; i++) {
            mesh.triangle(this.guiX(xs[0]), this.guiY(ys[0]), c, this.guiX(xs[i]), this.guiY(ys[i]), c,
                    this.guiX(xs[i + 1]), this.guiY(ys[i + 1]), c);
        }
        this.mesh(mesh);
    }

    // ------------------------------------------------------------------------------------------------ images

    public void image(Ui6Texture texture, float x, float y, float w, float h, float r, Ui6Canvas.Fit fit, float opacity) {
        this.canvas.image(texture, x * this.k, y * this.k, w * this.k, h * this.k, Style.corner(w, h, r) * this.k, fit,
                Ui6Color.withAlpha(UNTINTED, opacity));
    }

    /** A texture stretched exactly over the rectangle, with no smoothing at its edges (for tiles side by side). */
    public void tile(Ui6Texture texture, float x, float y, float w, float h, float u0, float v0, float u1, float v1, float opacity) {
        Mesh mesh = new Mesh(texture);
        int c = this.tint(Ui6Color.withAlpha(UNTINTED, opacity));
        mesh.quad(this.guiX(x), this.guiY(y), c, u0, v0, this.guiX(x), this.guiY(y + h), c, u0, v1,
                this.guiX(x + w), this.guiY(y + h), c, u1, v1, this.guiX(x + w), this.guiY(y), c, u1, v0);
        this.mesh(mesh);
    }

    /** The icon {@code name}, {@code size} board px square with its top left at (x, y), crisp at device pixels. */
    public void icon(String name, float x, float y, float size, int color) {
        this.icon(name, x, y, size, color, 1.9F);
    }

    public void icon(String name, float x, float y, float size, int color, float stroke) {
        int px = Math.max(1, Math.round(size * this.pixels()));
        this.sprite(Icons.line(name, px, color | 0xFF000000, stroke), x, y, (color >>> 24) / 255.0F);
    }

    /** A texture drawn pixel for pixel with its top left near (x, y). */
    public void sprite(Ui6Texture texture, float x, float y, float opacity) {
        float pixels = this.pixels();
        float unit = this.canvas.unit();
        // snap to the pixel grid so the drawing stays sharp
        float sx = Math.round((x * this.scale + this.tx) * this.k * unit);
        float sy = Math.round((y * this.scale + this.ty) * this.k * unit);
        float bx = (sx / (this.k * unit) - this.tx) / this.scale;
        float by = (sy / (this.k * unit) - this.ty) / this.scale;
        this.image(texture, bx, by, texture.width() / pixels, texture.height() / pixels, 0, Ui6Canvas.Fit.STRETCH, opacity);
    }

    // ------------------------------------------------------------------------------------------------ text

    public float textWidth(String text, float size, Weight weight) {
        return weight.font().width(text, Style.type(size) * this.k) / this.k;
    }

    /** Text whose line box starts at {@code y}; returns its width. */
    public float text(String text, float x, float y, float size, int color, Weight weight, Ui6Canvas.Align align) {
        return this.canvas.text(weight.font(), text, x * this.k, y * this.k, Style.type(size) * this.k, color, align) / this.k;
    }

    /** Text vertically centred on {@code cy}; returns its width. */
    public float mid(String text, float x, float cy, float size, int color, Weight weight) {
        return this.mid(text, x, cy, size, color, weight, Ui6Canvas.Align.LEFT);
    }

    public float mid(String text, float x, float cy, float size, int color, Weight weight, Ui6Canvas.Align align) {
        float h = weight.font().lineHeight(Style.type(size) * this.k) / this.k;
        return this.text(text, x, cy - h / 2 - size * 0.02F, size, color, weight, align);
    }

    /** Spaced-out capitals, for section headers. */
    public float tracked(String text, float x, float cy, float size, int color, Weight weight, float tracking) {
        float at = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            at += this.mid(ch, at, cy, size, color, weight) + tracking;
        }
        return at - x;
    }

    public String fit(String text, float size, Weight weight, float maxWidth) {
        return weight.font().fit(text, size * this.k, maxWidth * this.k);
    }

    @Override
    public void close() {
        this.canvas.end();
    }
}
