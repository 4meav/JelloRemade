package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.jspecify.annotations.Nullable;

/**
 * Buttons, cards, badges and key caps, written the way every widget is: ask {@link Ui6Input} what happened, ask
 * {@link Ui6Anim} for the spring-eased look for that state, draw it on the {@link Ui6Canvas}. Rectangles are root units
 * (draw with the canvas at its root transform, or pass the rectangle as it appears on screen).
 */
public final class Ui6Widgets {
    /**
     * Look of a button: filled with the accent, glass over the world, white text only (on glass), outlined, quiet fill, or
     * red. The last three follow the palette.
     */
    public enum ButtonKind { PRIMARY, GLASS, GHOST, SECONDARY, TONAL, DANGER }

    private static final int SLOT_HOVER = 0;
    private static final int SLOT_PRESS = 1;

    private Ui6Widgets() {
    }

    /** A white card with the card shadow. */
    public static void card(Ui6Canvas c, float x, float y, float w, float h) {
        float radius = Ui6Tokens.radius("card");
        c.shadow(x, y, w, h, radius, Ui6Tokens.shadow("card"));
        c.roundRect(x, y, w, h, radius, Ui6Theme.card());
    }

    /**
     * A button with spring hover and press: it grows a little under the pointer and presses in on click.
     *
     * @return true on the frame it was clicked (mouse released over it, or Enter/Space while focused)
     */
    public static boolean button(Ui6Canvas c, Ui6Input input, Ui6Anim anim, Object id, String label,
                                 float x, float y, float w, float h, ButtonKind kind) {
        Ui6Input.State state = input.widget(id, x, y, w, h, true);
        draw(c, anim, Ui6Palette.light(), state, id, null, label, x, y, w, h, Ui6Tokens.radius("control"),
                Ui6Tokens.type("label").size(), kind);
        return state.clicked();
    }

    /** A pill button, with an optional leading icon. {@code label} may be empty (icon only). */
    public static boolean button(Ui6Context ui, Object id, @Nullable Ui6Icon icon, String label,
                                 float x, float y, float w, float h, ButtonKind kind) {
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        draw(ui.canvas(), ui.anim, ui.palette(), state, id, icon, label, x, y, w, h, Ui6Tokens.radius("button"), textSize(h), kind);
        return state.clicked();
    }

    public static boolean button(Ui6Context ui, Object id, String label, float x, float y, float w, float h, ButtonKind kind) {
        return button(ui, id, null, label, x, y, w, h, kind);
    }

    /** The width {@link #button} wants for this icon and label at height {@code h}. */
    public static float buttonWidth(Ui6Context ui, @Nullable Ui6Icon icon, String label, float h) {
        float text = label.isEmpty() ? 0.0F : ui.textWidth(Ui6Context.medium(), label, textSize(h));
        float glyph = icon == null ? 0.0F : textSize(h) + (label.isEmpty() ? 0.0F : 6.0F);
        return label.isEmpty() ? h : text + glyph + h;
    }

    /** A square button with an icon ({@code TONAL} on a surface, {@code SECONDARY} floating over content). */
    public static boolean iconButton(Ui6Context ui, Object id, Ui6Icon icon, float x, float y, float size, ButtonKind kind) {
        Ui6Input.State state = ui.input.widget(id, x, y, size, size, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        draw(ui.canvas(), ui.anim, ui.palette(), state, id, icon, "", x, y, size, size, Math.min(Ui6Tokens.radius("button"), size * 0.32F), size * 0.42F,
                kind);
        return state.clicked();
    }

    private static float textSize(float height) {
        if (height >= 40.0F) {
            return Ui6Tokens.type("label").size();
        }

        return height >= 30.0F ? Ui6Tokens.type("button").size() : Ui6Tokens.type("control").size() - 1.0F;
    }

    static void draw(Ui6Canvas c, Ui6Anim anim, Ui6Palette palette, Ui6Input.State state, Object id,
                             @Nullable Ui6Icon icon, String label, float x, float y, float w, float h, float radius,
                             float size, ButtonKind kind) {
        float hover = anim.value01(id, SLOT_HOVER, state.hovered() ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float press = anim.value01(id, SLOT_PRESS, state.pressed() ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float cx = x + w * 0.5F;
        float cy = y + h * 0.5F;

        c.push();
        c.scaleAbout(1.0F + 0.03F * hover - 0.045F * press, cx, cy);

        int textColor;
        int onDark = Ui6Tokens.color("onDark");
        switch (kind) {
            case PRIMARY -> {
                int fill = Ui6Color.lerp(Ui6Color.lerp(Ui6Theme.accent(), Ui6Theme.accentHover(), hover), Ui6Theme.accentPressed(), press);
                // The glow takes the accent; how strong it is comes from shadow.accent's alpha (none in Jello 5).
                ShadowStyle glow = Ui6Tokens.shadow("accent");
                c.shadow(x, y, w, h, radius, glow.withColor(Ui6Color.withAlpha(Ui6Theme.accent(),
                        Math.min(1.0F, Ui6Color.alpha(glow.color()) / 255.0F * (0.67F + 0.44F * hover)))));
                c.roundRect(x, y, w, h, radius, fill);
                textColor = Ui6Theme.onAccent();
            }
            case DANGER -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.lighten(palette.danger(), 0.12F * hover));
                textColor = onDark;
            }
            case SECONDARY -> {
                c.shadow(x, y, w, h, radius, Ui6Tokens.shadow("card").withAlphaScale(0.6F));
                c.roundRect(x, y, w, h, radius, Ui6Color.lerp(palette.surface(), palette.field(), hover), 1.0F, palette.divider());
                textColor = palette.ink();
            }
            case TONAL -> {
                c.roundRect(x, y, w, h, radius, palette.field());
                c.roundRect(x, y, w, h, radius, Ui6Color.mulAlpha(palette.hover(), hover + press));
                textColor = palette.ink();
            }
            case GLASS -> {
                int fill = Ui6Color.withAlpha(onDark, 0.14F + 0.14F * hover + 0.08F * press);
                c.roundRect(x, y, w, h, radius, fill, 1.0F, Ui6Color.withAlpha(onDark, 0.38F + 0.22F * hover));
                textColor = onDark;
            }
            default -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.withAlpha(onDark, 0.14F * hover + 0.08F * press));
                textColor = Ui6Color.withAlpha(onDark, 0.78F + 0.22F * hover);
            }
        }

        Ui6Font font = Ui6Font.of(Ui6Tokens.type("label"));
        float textWidth = label.isEmpty() ? 0.0F : c.textWidth(font, label, size);
        float glyph = icon == null ? 0.0F : size + 1.0F;
        float gap = icon != null && !label.isEmpty() ? 6.0F : 0.0F;
        float left = cx - (glyph + gap + textWidth) * 0.5F;
        if (icon != null) {
            icon.draw(c, left + glyph * 0.5F, cy, glyph, textColor);
        }

        if (!label.isEmpty()) {
            c.text(font, label, left + glyph + gap, cy - c.lineHeight(font, size) * 0.5F, size, textColor);
        }

        if (state.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, radius + 3.0F, 0, Ui6Tokens.size("focusRing"),
                    Ui6Color.withAlpha(Ui6Theme.accent(), 0.9F));
        }

        c.pop();
    }

    // ------------------------------------------------------------------------------------------------ small pieces

    /** A small coloured label ("New", "Nether") with its left edge at {@code x}. Returns its width. */
    public static float badge(Ui6Context ui, String label, float x, float centerY, int color) {
        float size = Ui6Tokens.type("micro").size();
        float h = Ui6Tokens.size("badgeHeight");
        float w = ui.textWidth(Ui6Context.medium(), label, size) + 14.0F;
        ui.canvas().roundRect(x, centerY - h * 0.5F, w, h, Ui6Tokens.radius("badge"), Ui6Color.withAlpha(color, 0.14F));
        ui.textMiddle(Ui6Context.medium(), label, x + w * 0.5F, centerY, size, color, Ui6Canvas.Align.CENTER);
        return w;
    }

    /** A keyboard key ("Esc", "F8"). Returns its width. */
    public static float keycap(Ui6Context ui, String key, float x, float centerY) {
        float size = Ui6Tokens.type("small").size();
        float h = Ui6Tokens.size("keycapHeight");
        float w = Math.max(h, ui.textWidth(Ui6Context.medium(), key, size) + 12.0F);
        Ui6Palette p = ui.palette();
        ui.canvas().roundRect(x, centerY - h * 0.5F, w, h, Ui6Tokens.radius("keycap"), p.field(), 1.0F, p.divider());
        ui.textMiddle(Ui6Context.medium(), key, x + w * 0.5F, centerY, size, p.muted(), Ui6Canvas.Align.CENTER);
        return w;
    }

    public static void divider(Ui6Context ui, float x, float y, float w) {
        ui.canvas().rect(x, y, w, 1.0F, ui.palette().divider());
    }

    /** A surface card in the palette's colours, with the card shadow. */
    public static void surface(Ui6Context ui, float x, float y, float w, float h, float radius) {
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, w, h, radius, Ui6Tokens.shadow("card"));
        c.roundRect(x, y, w, h, radius, ui.palette().surface());
    }

    /** Spring used for appear animations (a card sliding up and fading in). */
    public static Spring.Params appearSpring() {
        return Ui6Tokens.spring("bouncy");
    }
}
