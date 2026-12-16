package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The module list's rows on UI 6 (the list's state and motion stay in {@code ActiveMods}). All lengths are window
 * units. Jello 5: white Helvetica over the soft shadow image; Jello 6: white SF UI with a soft text shadow.
 */
public final class ActiveModsView {
    /** The old soft blob behind each row. */
    private static final String SHADOW = "assets/sigma/gui/alt/shadow.png";

    private ActiveModsView() {
    }

    /**
     * One row this frame: its top, its text ({@code line} is name plus suffix), how far it is shown (0..1) and its
     * switch-on glow (0..1).
     */
    public record Row(float y, String name, String suffix, String line, float shown, float pulse) {
    }

    /** The line height for a "Size" setting's font size (the old fonts' heights). */
    public static float rowHeight(int size) {
        return switch (size) {
            case 20 -> HudLook.number("activemods.row.normal", 25.0F, 25.0F);
            case 18 -> HudLook.number("activemods.row.small", 23.0F, 23.0F);
            default -> HudLook.number("activemods.row.tiny", 18.0F, 18.0F);
        };
    }

    public static float width(String line, int size) {
        return HudLook.text().width(line, size, HudLook.unit());
    }

    /** Draws one row; {@code right} is the list's right edge and {@code margin} its distance from the screen's. */
    public static void row(Ui6Canvas c, Row row, float right, float margin, int size) {
        Ui6Font font = HudLook.text();
        float lineWidth = width(row.line(), size);
        float height = rowHeight(size);
        float shown = row.shown();
        int accent = Ui6Theme.accent();
        if (row.pulse() > 0.0F) {
            // Accent glow on the row's slot (it does not slide), feathered by three nested layers.
            for (int layer = 0; layer < 3; layer++) {
                float grow = 6.0F - 2.5F * layer;
                c.roundRect(right - lineWidth - grow, row.y() - grow / 2.0F, lineWidth + grow * 2.0F, height + grow,
                        Math.min(6.0F, grow + 2.0F), HudLook.alpha(accent, 0.16F * row.pulse()));
            }
        }

        // Slides in from the right edge: a hidden row sits one line width plus the margin to the right.
        float slide = (1.0F - shown) * (lineWidth + margin);
        float x = right - lineWidth + slide;

        float shadow = HudLook.number("activemods.shadow", 0.36F, 0.0F);
        Ui6Texture blob = shadow > 0.0F ? Ui6Texture.resource(SHADOW) : null;
        if (blob != null) {
            float strength = (float) Math.sqrt(Math.min(1.2F, lineWidth / 63.0F));
            c.image(blob, right + slide - lineWidth * 1.5F - 20.0F, row.y() - 20.0F, lineWidth * 3.0F, height + 41.0F, 0.0F,
                    Ui6Canvas.Fit.STRETCH, HudLook.alpha(0xFEFEFE, shadow * shown * strength));
        }

        int textShadow = HudLook.color("activemods.textShadow", 0x00000000, 0x73000000);
        if (textShadow >>> 24 != 0) {
            c.textGlow(font, row.line(), x, row.y() + 1.0F, size, HudLook.alpha(textShadow, (textShadow >>> 24) / 255.0F * shown),
                    3.0F, Ui6Canvas.Align.LEFT);
        }

        int color = HudLook.color("activemods.color", 0xFFFFFFFF, 0xFFFFFFFF);
        c.text(font, row.name(), x, row.y(), size, HudLook.alpha(color, shown * 0.95F));
        if (!row.suffix().isEmpty()) {
            // The module's suffix, right-aligned after the name, dimmer.
            c.text(font, row.suffix(), right + slide, row.y(), size, HudLook.alpha(color, shown * 0.5F), Ui6Canvas.Align.RIGHT);
        }
        if (row.pulse() > 0.0F) {
            // The text takes the accent tint too, fading back to white.
            c.text(font, row.line(), x, row.y(), size, HudLook.alpha(accent, 0.7F * row.pulse() * shown));
        }
    }
}
