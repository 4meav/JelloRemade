package com.mentalfrostbyte.jello.gui.ui6.vanilla;

import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.joml.Matrix3x2fc;

import java.util.function.Consumer;

/**
 * What Jello adds to vanilla's own screens, drawn on UI 6. Coordinates are vanilla's GUI units under its current pose.
 * Jello 6 draws Jello's own shapes ({@link #six()}); Jello 5 keeps the look these additions had: vanilla's widgets, and
 * the same flat fills.
 */
public final class VanillaUi {
    /** GUI units per pixel of the Jello 6 boards: they are 720p, and 1080p at GUI scale 2 is 960 x 540 GUI units. */
    public static final float BOARD = 0.75F;
    /** How far a disabled control fades. */
    private static final float DISABLED = 0.45F;

    private VanillaUi() {
    }

    public static boolean six() {
        return GuiUx.six();
    }

    /** Runs {@code painter} on a canvas placed like vanilla's current pose (translation and uniform scale). */
    public static void draw(GuiGraphicsExtractor graphics, Consumer<Ui6Canvas> painter) {
        try (Ui6Canvas canvas = new Ui6Canvas(graphics)) {
            if (!canvas.isEnabled()) {
                return;
            }
            Window window = Minecraft.getInstance().getWindow();
            float units = (float) window.getWidth() / Math.max(1, window.getGuiScaledWidth()) / canvas.unit();
            Matrix3x2fc pose = graphics.pose();
            canvas.translate(pose.m20() * units, pose.m21() * units);
            canvas.scaleAbout(pose.m00() * units, 0.0F, 0.0F);
            painter.accept(canvas);
        }
    }

    /** A flat fill; Jello 6 rounds it by the radius token {@code radius}. */
    public static void box(Ui6Canvas c, float x, float y, float w, float h, String radius, int color) {
        if (six()) {
            c.roundRect(x, y, w, h, Ui6Tokens.radius(radius) * BOARD, color);
        } else {
            c.rect(x, y, w, h, color);
        }
    }

    /** Jello 6: a button on dark glass, in place of vanilla's stone sprite. */
    static void button(Ui6Canvas c, AbstractWidget widget) {
        float x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
        c.push();
        c.opacity(widget.getAlpha() * (widget.active ? 1.0F : DISABLED));
        pill(c, x, y, w, h, widget.active && (widget.isHovered() || widget.isFocused()));
        centered(c, widget.getMessage().getString(), x + w / 2.0F, y, h, Ui6Palette.glass().ink());
        c.pop();
    }

    /** Jello 6: the button filled with the accent, its key after the label. */
    static void accentButton(Ui6Canvas c, AbstractWidget widget, String key) {
        float x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
        float size = Ui6Tokens.type("button").size() * BOARD;
        String label = widget.getMessage().getString();
        float labelW = c.textWidth(Ui6Context.medium(), label, size);
        float gap = key.isEmpty() ? 0.0F : size * 0.5F;
        float keyW = key.isEmpty() ? 0.0F : c.textWidth(Ui6Context.medium(), key, size);
        boolean lit = widget.active && (widget.isHovered() || widget.isFocused());
        float at = x + (w - labelW - gap - keyW) / 2.0F;
        c.push();
        c.opacity(widget.getAlpha() * (widget.active ? 1.0F : DISABLED));
        c.roundRect(x, y, w, h, Math.min(Ui6Tokens.radius("button") * BOARD, h / 2.0F),
                lit ? Ui6Color.lighten(Ui6Theme.accent(), 0.12F) : Ui6Theme.accent());
        text(c, label, at, y, h, 0xFFFFFFFF, Ui6Canvas.Align.LEFT);
        text(c, key, at + labelW + gap, y, h, 0xB3FFFFFF, Ui6Canvas.Align.LEFT);
        c.pop();
    }

    /** Jello 6: a slider on the same pill, the accent up to a slim handle and the value's name in the middle. */
    public static void slider(Ui6Canvas c, AbstractWidget widget, double value) {
        float x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
        float handle = 4.0F;
        float inset = 2.0F;
        float at = x + inset + (float) value * (w - handle - inset * 2.0F);
        c.push();
        c.opacity(widget.getAlpha() * (widget.active ? 1.0F : DISABLED));
        pill(c, x, y, w, h, widget.active && (widget.isHovered() || widget.isFocused()));
        c.roundRect(x + inset, y + inset, at + handle - x - inset, h - inset * 2.0F, (h - inset * 2.0F) / 2.0F,
                Ui6Color.withAlpha(Ui6Theme.accent(), 0.6F));
        c.roundRect(at, y + inset + 1.0F, handle, h - inset * 2.0F - 2.0F, handle / 2.0F, Ui6Tokens.color("knob"));
        centered(c, widget.getMessage().getString(), x + w / 2.0F, y, h, Ui6Palette.glass().ink());
        c.pop();
    }

    /** Jello 6: a line of text in the UI face, centred on the height {@code h} from {@code y}. */
    public static void text(Ui6Canvas c, String text, float x, float y, float h, int color, Ui6Canvas.Align align) {
        float size = Ui6Tokens.type("button").size() * BOARD;
        c.text(Ui6Context.medium(), text, x, y + (h - Ui6Context.medium().lineHeight(size)) / 2.0F, size, color, align);
    }

    private static void centered(Ui6Canvas c, String text, float centerX, float y, float h, int color) {
        text(c, text, centerX, y, h, color, Ui6Canvas.Align.CENTER);
    }

    /** The dark glass behind a button or slider, as on the HUD's cards; an accent edge under the pointer or focus. */
    private static void pill(Ui6Canvas c, float x, float y, float w, float h, boolean lit) {
        Ui6Palette palette = Ui6Palette.glass();
        float radius = Math.min(Ui6Tokens.radius("button") * BOARD, h / 2.0F);
        c.roundRect(x, y, w, h, radius, palette.surface(), BOARD, lit ? Ui6Theme.accent() : palette.divider());
        if (lit) {
            c.roundRect(x, y, w, h, radius, palette.hover());
        }
    }
}
