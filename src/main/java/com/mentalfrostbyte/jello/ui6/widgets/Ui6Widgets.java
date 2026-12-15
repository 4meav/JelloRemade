package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The first few widgets, written the way every later one is: ask {@link Ui6Input} what happened, ask {@link Ui6Anim} for the
 * spring-eased look for that state, draw it on the {@link Ui6Canvas}. Rectangles are root logical units (draw with the canvas at
 * its root transform, or pass the rectangle as it appears on screen).
 */
public final class Ui6Widgets {
    /** Look of a {@link #button}: filled with the accent, glass over the world, or text only. */
    public enum ButtonKind { PRIMARY, GLASS, GHOST }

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
        float hover = anim.value01(id, SLOT_HOVER, state.hovered() ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float press = anim.value01(id, SLOT_PRESS, state.pressed() ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float radius = Ui6Tokens.radius("control");
        float cx = x + w * 0.5F;
        float cy = y + h * 0.5F;

        c.push();
        c.scaleAbout(1.0F + 0.03F * hover - 0.045F * press, cx, cy);

        int textColor;
        switch (kind) {
            case PRIMARY -> {
                int fill = Ui6Color.lerp(Ui6Color.lerp(Ui6Theme.accent(), Ui6Theme.accentHover(), hover), Ui6Theme.accentPressed(), press);
                c.shadow(x, y, w, h, radius, Ui6Tokens.shadow("accent").withColor(Ui6Color.withAlpha(Ui6Theme.accent(), 0.30F + 0.20F * hover)));
                c.roundRect(x, y, w, h, radius, fill);
                textColor = Ui6Theme.onAccent();
            }
            case GLASS -> {
                int fill = Ui6Color.withAlpha(0xFFFFFFFF, 0.14F + 0.14F * hover + 0.08F * press);
                c.roundRect(x, y, w, h, radius, fill, 1.0F, Ui6Color.withAlpha(0xFFFFFFFF, 0.38F + 0.22F * hover));
                textColor = 0xFFFFFFFF;
            }
            default -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.withAlpha(0xFFFFFFFF, 0.14F * hover + 0.08F * press));
                textColor = Ui6Color.withAlpha(0xFFFFFFFF, 0.78F + 0.22F * hover);
            }
        }

        Ui6Tokens.TypeStyle style = Ui6Tokens.type("label");
        Ui6Font font = Ui6Font.of(style);
        c.text(font, label, cx, y + (h - font.lineHeight(style.size())) * 0.5F, style.size(), textColor, Ui6Canvas.Align.CENTER);

        if (state.focusVisible()) {
            c.roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, radius + 3.0F, 0, 2.0F, Ui6Color.withAlpha(Ui6Theme.accent(), 0.9F));
        }

        c.pop();
        return state.clicked();
    }

    /** Spring used for appear animations (a card sliding up and fading in). */
    public static Spring.Params appearSpring() {
        return Ui6Tokens.spring("bouncy");
    }
}
