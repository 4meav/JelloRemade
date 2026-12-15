package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.jspecify.annotations.Nullable;

/** The Network boards' colours and the few controls their screens repeat. Sizes are logical units (the boards' pixels). */
public final class NetStyle {
    public static final int TEXT = 0xFF1D1D1F;
    public static final int SUB = 0xFF5B5B63;
    public static final int BODY = 0xFF3A3A40;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int WHITE_SOFT = 0xD1FFFFFF;
    public static final int BLUE = 0xFF1B74D6;
    public static final int ACCENT = 0xFF3D99F6;
    public static final int ONLINE = 0xFF2BA66A;
    public static final int OFFLINE_RING = 0xFF8A909C;
    public static final int FIELD = 0xFFF4F5F7;
    public static final int SOFT = 0xFFEBEDF1;
    public static final int OUTLINE = 0xFFBFC8D4;
    public static final int DIVIDER = 0xFFE6E8EC;
    public static final int HOVER = 0xFFE6F0FC;
    public static final int DANGER = 0xFF9A2B1F;

    public static final GlassStyle DARK_GLASS = new GlassStyle(0xFF0E141E, 0.62F, 1.5F, 1.0F, 0.16F,
            new ShadowStyle(0.0F, 10.0F, 34.0F, 0.0F, 0x59000000));
    public static final ShadowStyle PANEL_SHADOW = new ShadowStyle(0.0F, 20.0F, 60.0F, 0.0F, 0x61000000);

    /** Kinds of pill button. */
    public enum Kind {
        PRIMARY, SOFT, OUTLINE, GLASS, PLAIN
    }

    /** A frame's canvas, pointer and springs. {@code in} is null for things that cannot be clicked (the HUD). */
    public record Ui(Ui6Canvas c, @Nullable Ui6Input in, Ui6Anim anim) {
        public Ui6Input.State widget(Object id, float x, float y, float w, float h) {
            return this.in == null ? new Ui6Input.State(false, false, false, false, false)
                    : this.in.widget(id, x, y, w, h, true);
        }

        public float hover(Object id, boolean hovered) {
            return this.anim.value01(id, 0, hovered ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        }
    }

    private NetStyle() {
    }

    public static Ui6Font body() {
        return Ui6Font.get("body");
    }

    public static Ui6Font medium() {
        return Ui6Font.get("bodyMedium");
    }

    /** Text whose line box is centred on {@code centreY}. Returns its width. */
    public static float line(Ui6Canvas c, Ui6Font font, String text, float x, float centreY, float size, int color,
                             Ui6Canvas.Align align) {
        return c.text(font, text, x, centreY - font.lineHeight(size) / 2.0F, size, color, align);
    }

    public static float line(Ui6Canvas c, Ui6Font font, String text, float x, float centreY, float size, int color) {
        return line(c, font, text, x, centreY, size, color, Ui6Canvas.Align.LEFT);
    }

    /** A pill button; true when it was clicked this frame. */
    public static boolean pill(Ui ui, Object id, float x, float y, float w, float h, String label, float size,
                               Kind kind, @Nullable NetIcons icon) {
        Ui6Canvas c = ui.c();
        Ui6Input.State state = ui.widget(id, x, y, w, h);
        float hover = ui.hover(id, state.hovered());
        int text = TEXT;
        Ui6Font font = body();
        switch (kind) {
            case PRIMARY -> {
                c.roundRect(x, y, w, h, h / 2.0F, Ui6Color.lerp(BLUE, ACCENT, hover));
                text = WHITE;
                font = medium();
            }
            case SOFT -> c.roundRect(x, y, w, h, h / 2.0F, Ui6Color.lerp(SOFT, 0xFFDFE3EA, hover));
            case OUTLINE -> c.roundRect(x, y, w, h, h / 2.0F, Ui6Color.lerp(WHITE, FIELD, hover), 1.0F, OUTLINE);
            case GLASS -> {
                c.roundRect(x, y, w, h, h / 2.0F, Ui6Color.lerp(0x14FFFFFF, 0x2EFFFFFF, hover), 1.0F, 0x73FFFFFF);
                text = WHITE;
            }
            case PLAIN -> {
                c.roundRect(x, y, w, h, h / 2.0F, Ui6Color.mulAlpha(FIELD, hover));
                text = SUB;
            }
        }

        if (state.focusVisible()) {
            c.roundRect(x - 2.0F, y - 2.0F, w + 4.0F, h + 4.0F, h / 2.0F + 2.0F, 0, 2.0F, ACCENT);
        }

        float textWidth = font.width(label, size);
        float iconSize = icon == null ? 0.0F : size + 1.0F;
        float left = x + (w - textWidth - (icon == null ? 0.0F : iconSize + 7.0F)) / 2.0F;
        if (icon != null) {
            icon.draw(c, left, y + (h - iconSize) / 2.0F, iconSize, text);
            left += iconSize + 7.0F;
        }

        line(c, font, label, left, y + h / 2.0F, size, text);
        return state.clicked();
    }

    /** The width of a pill holding {@code label} with {@code padding} either side. */
    public static float pillWidth(String label, float size, Kind kind, float padding, boolean icon) {
        Ui6Font font = kind == Kind.PRIMARY ? medium() : body();
        return font.width(label, size) + padding * 2.0F + (icon ? size + 8.0F : 0.0F);
    }

    public static boolean roundButton(Ui ui, Object id, float x, float y, float size, NetIcons icon, float iconSize,
                                      int fill, int color) {
        Ui6Input.State state = ui.widget(id, x, y, size, size);
        float hover = ui.hover(id, state.hovered());
        ui.c().roundRect(x, y, size, size, size / 2.0F, Ui6Color.lerp(fill, Ui6Color.lerp(fill, 0xFF9AA3B2, 0.25F), hover));
        if (state.focusVisible()) {
            ui.c().ring(x + size / 2.0F, y + size / 2.0F, size / 2.0F + 3.0F, 2.0F, ACCENT);
        }

        icon.draw(ui.c(), x + (size - iconSize) / 2.0F, y + (size - iconSize) / 2.0F, iconSize, color);
        return state.clicked();
    }

    /** The 46 x 28 switch; true when it was clicked (the owner flips the value). */
    public static boolean toggle(Ui ui, Object id, float x, float y, boolean on) {
        Ui6Input.State state = ui.widget(id, x, y, 46.0F, 28.0F);
        float t = ui.anim().value01(id, 1, on ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, 46.0F, 28.0F, 14.0F, Ui6Color.lerp(OFFLINE_RING, 0xFF2F86E4, t));
        if (state.focusVisible()) {
            c.roundRect(x - 2.0F, y - 2.0F, 50.0F, 32.0F, 16.0F, 0, 2.0F, ACCENT);
        }

        float knob = x + 3.0F + 18.0F * t;
        c.shadow(knob, y + 3.0F, 22.0F, 22.0F, 11.0F, new ShadowStyle(0.0F, 1.0F, 3.0F, 0.0F, 0x4D000000));
        c.circle(knob + 11.0F, y + 14.0F, 11.0F, WHITE);
        return state.clicked();
    }

    /** The Jello "J" badge: a rounded accent square with the J. */
    public static void badge(Ui6Canvas c, float x, float y, float size) {
        c.roundRect(x, y, size, size, size * 0.31F, ACCENT);
        NetIcons.J.draw(c, x, y, size, WHITE);
    }

    /** The "Jello user" chip, 20 high; returns its width. */
    public static float userChip(Ui6Canvas c, float x, float y, int fill, int textColor) {
        String label = "Jello user";
        float width = 4.0F + 12.0F + 5.0F + medium().width(label, 12.0F) + 8.0F;
        c.roundRect(x, y, width, 20.0F, 10.0F, fill);
        badge(c, x + 4.0F, y + 4.0F, 12.0F);
        line(c, medium(), label, x + 21.0F, y + 10.0F, 12.0F, textColor);
        return width;
    }

    /** The presence dot: in game (blue), online (green) or offline (a white dot with a grey ring), with a border. */
    public static void statusDot(Ui6Canvas c, float centreX, float centreY, float diameter, NetModels.State state,
                                 int border) {
        c.circle(centreX, centreY, diameter / 2.0F + 2.0F, border);
        switch (state) {
            case IN_GAME -> c.circle(centreX, centreY, diameter / 2.0F, ACCENT);
            case ONLINE -> c.circle(centreX, centreY, diameter / 2.0F, ONLINE);
            case OFFLINE -> {
                c.circle(centreX, centreY, diameter / 2.0F, OFFLINE_RING);
                c.circle(centreX, centreY, diameter / 2.0F - 2.0F, WHITE);
            }
        }
    }

    /** A key cap on dark glass, 24 high; returns its width. */
    public static float keycap(Ui6Canvas c, float x, float y, String key) {
        float width = Math.max(24.0F, medium().width(key, 12.0F) + 14.0F);
        c.roundRect(x, y, width, 24.0F, 7.0F, 0x2EFFFFFF, 1.0F, 0x4DFFFFFF);
        line(c, medium(), key, x + width / 2.0F, y + 12.0F, 12.0F, WHITE, Ui6Canvas.Align.CENTER);
        return width;
    }
}
