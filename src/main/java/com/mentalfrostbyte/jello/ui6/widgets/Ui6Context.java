package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.cursor.CursorType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Everything a widget needs, one per screen: the canvas of the frame being drawn, the input, the springs, the palette, the
 * widgets' kept state, and the layer on top (menus, dialogs, tooltips). A {@link Ui6Screen} drives it.
 *
 * <p>Ids: every interactive widget takes an {@code id} that must be unique on the screen and stay the same between frames
 * (a string, or a record like {@code new RowId("friends", uuid)}).
 */
public final class Ui6Context {
    private static final long TOOLTIP_DELAY = 450L;

    public final Ui6Input input = new Ui6Input();
    public final Ui6Anim anim = new Ui6Anim();

    private final List<Runnable> overlays = new ArrayList<>();
    private final Map<Object, Object> states = new HashMap<>();
    private final Ui6Menu menu = new Ui6Menu();
    private @Nullable Ui6Palette palette;
    private @Nullable Ui6Canvas canvas;
    private @Nullable GuiGraphicsExtractor graphics;
    private float density = 1.0F;
    private long millis;
    private float seconds;
    private @Nullable Object tooltipId;
    private @Nullable String tooltipText;
    private long tooltipSince;

    /**
     * Starts a frame.
     *
     * @param density  logical units per design unit (1.5 for a 1280 x 720 design, see {@code Ui6Canvas})
     * @param pointerX pointer in design units, or -1 when there is no pointer
     * @return false when UI 6 cannot draw (a pipeline failed): draw nothing
     */
    public boolean begin(GuiGraphicsExtractor graphics, float density, float pointerX, float pointerY) {
        long now = SigmaClock.millis();
        this.seconds = this.millis == 0L ? 0.0F : Math.min(0.1F, (now - this.millis) / 1000.0F);
        this.millis = now;
        this.graphics = graphics;
        this.density = density;
        this.input.beginFrame(pointerX, pointerY);
        this.overlays.clear();
        this.tooltipText = null;
        this.canvas = new Ui6Canvas(graphics, density);
        return this.canvas.isEnabled();
    }

    /** Draws the top layer and submits the frame. */
    public void end() {
        Ui6Canvas c = this.canvas;
        if (c == null) {
            return;
        }

        // An overlay may add another (a dropdown inside a dialog): run by index.
        for (int i = 0; i < this.overlays.size(); i++) {
            this.overlays.get(i).run();
        }

        this.menu.draw(this);
        this.drawTooltip();
        c.end();
        this.canvas = null;
    }

    public Ui6Canvas canvas() {
        if (this.canvas == null) {
            throw new IllegalStateException("Only between begin() and end()");
        }

        return this.canvas;
    }

    public GuiGraphicsExtractor graphics() {
        this.canvas();
        return this.graphics;
    }

    /** Window size in design units. */
    public float width() {
        return this.canvas().rootWidth();
    }

    public float height() {
        return this.canvas().rootHeight();
    }

    public float density() {
        return this.density;
    }

    /** Milliseconds on the UI clock ({@code SigmaClock}) at the start of this frame. */
    public long millis() {
        return this.millis;
    }

    /** Seconds since the previous frame, at most 0.1. */
    public float seconds() {
        return this.seconds;
    }

    /** The screen's palette in the active style's colours; the light one unless another was set. */
    public Ui6Palette palette() {
        return this.palette == null ? Ui6Palette.light() : this.palette.current();
    }

    public void setPalette(Ui6Palette palette) {
        this.palette = palette;
    }

    /** Kept state for {@code id}, made on first use (a scroll position, a pending choice). */
    @SuppressWarnings("unchecked")
    public <T> T state(Object id, Supplier<T> factory) {
        return (T) this.states.computeIfAbsent(id, key -> factory.get());
    }

    /** Draws after everything else on the screen, so it lies on top and takes the pointer first. */
    public void overlay(Runnable draw) {
        this.overlays.add(draw);
    }

    /** The screen's one popup menu. */
    public Ui6Menu menu() {
        return this.menu;
    }

    /** Call after a widget: shows {@code text} by the pointer once {@code hovered} has lasted a moment. */
    public void tooltip(Object id, boolean hovered, String text) {
        if (hovered) {
            if (!id.equals(this.tooltipId)) {
                this.tooltipId = id;
                this.tooltipSince = this.millis;
            }

            this.tooltipText = text;
        } else if (id.equals(this.tooltipId)) {
            this.tooltipId = null;
        }
    }

    private void drawTooltip() {
        boolean shown = this.tooltipText != null && this.millis - this.tooltipSince >= TOOLTIP_DELAY;
        float t = this.anim.appear("ui6.tooltip", 0, shown, Ui6Tokens.spring("quick"));
        if (this.tooltipText == null || t <= 0.01F) {
            return;
        }

        Ui6Canvas c = this.canvas();
        float size = Ui6Tokens.type("caption").size();
        float w = c.textWidth(medium(), this.tooltipText, size) + 18.0F;
        float h = Ui6Tokens.size("tooltipHeight");
        float x = Math.max(4.0F, Math.min(this.input.pointerX() - w * 0.5F, this.width() - w - 4.0F));
        float y = this.input.pointerY() - h - 12.0F;
        if (y < 4.0F) {
            y = this.input.pointerY() + 22.0F;
        }

        c.push();
        c.opacity(t);
        float radius = Ui6Tokens.radius("tooltip");
        c.shadow(x, y, w, h, radius, Ui6Tokens.shadow("popover"));
        c.roundRect(x, y, w, h, radius, Ui6Tokens.color("tooltip"));
        this.textMiddle(medium(), this.tooltipText, x + w * 0.5F, y + h * 0.5F, size, Ui6Tokens.color("tooltipInk"),
                Ui6Canvas.Align.CENTER);
        c.pop();
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** SF Display Medium: labels, buttons, titles of rows. */
    public static Ui6Font medium() {
        return Ui6Font.get("ui");
    }

    /** SF Display Regular: secondary text. */
    public static Ui6Font regular() {
        return Ui6Font.get("uiRegular");
    }

    /** Helvetica Neue Light: large headings and paragraphs, as in Jello's old UI. */
    public static Ui6Font light() {
        return Ui6Font.get("body");
    }

    public static Ui6Font bold() {
        return Ui6Font.get("title");
    }

    /** Text with the top of its line box at {@code y}. Returns its width. */
    public float text(Ui6Font font, String text, float x, float y, float size, int color) {
        return this.canvas().text(font, text, x, y, size, color);
    }

    /** Text centred vertically on {@code centerY}. Returns its width. */
    public float textMiddle(Ui6Font font, String text, float x, float centerY, float size, int color, Ui6Canvas.Align align) {
        Ui6Canvas c = this.canvas();
        return c.text(font, text, x, centerY - c.lineHeight(font, size) * 0.5F, size, color, align);
    }

    public float textMiddle(Ui6Font font, String text, float x, float centerY, float size, int color) {
        return this.textMiddle(font, text, x, centerY, size, color, Ui6Canvas.Align.LEFT);
    }

    public float textWidth(Ui6Font font, String text, float size) {
        return this.canvas().textWidth(font, text, size);
    }

    /** Wrapped text from {@code y} down; returns the height used. */
    public float paragraph(Ui6Font font, String text, float x, float y, float w, float size, int color, int maxLines) {
        Ui6Canvas c = this.canvas();
        float line = c.lineHeight(font, size) * 1.08F;
        float at = y;
        for (String part : c.wrap(font, text, size, w, maxLines)) {
            c.text(font, part, x, at, size, color);
            at += line;
        }

        return at - y;
    }

    /** The blurred, dimmed world behind a full screen ({@code dim} 0 to 1). Draw it first. */
    public void dimWorld(float dim) {
        GlassStyle scrim = Ui6Tokens.glass("scrim");
        this.canvas().glass(0.0F, 0.0F, this.width(), this.height(), 0.0F,
                new GlassStyle(scrim.tint(), Math.max(0.0F, Math.min(1.0F, dim)), scrim.saturation(), 0.0F, 0.0F, null,
                        scrim.dimBright()));
    }

    /** The pointer's shape while it is over something (hand, text beam). */
    public void cursor(CursorType cursor) {
        this.graphics().requestCursor(cursor);
    }

    /** Hover amount 0..1 for {@code id}, eased. */
    float hover(Object id, boolean hovered) {
        return this.anim.value01(id, 0, hovered ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
    }

    /** A spring for "is this on": toggles, sliding selections. */
    static Spring.Params slide() {
        return Ui6Tokens.spring("snappy");
    }

    /** A keyboard focus outline around a rounded box. */
    void focusRing(Ui6Input.State state, float x, float y, float w, float h, float radius) {
        if (state.focusVisible()) {
            this.canvas().roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, radius + 3.0F, 0, Ui6Tokens.size("focusRing"),
                    Ui6Color.withAlpha(com.mentalfrostbyte.jello.ui6.Ui6Theme.accent(), 0.9F));
        }
    }
}
