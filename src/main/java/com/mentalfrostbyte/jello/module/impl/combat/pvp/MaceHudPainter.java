package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The Mace HUD around the crosshair: the ring, the fall height on the left and the readout on the right. It keeps its
 * pixel size at any GUI scale.
 */
final class MaceHudPainter {
    /** @param killsFrom the shortest fall that kills, negative when none does */
    record Reading(float damage, float health, double killsFrom, String enchantment) {
        boolean lethal() {
            return this.damage >= this.health;
        }
    }

    record Options(boolean ring, boolean number, boolean height, boolean lethalMark, boolean hearts, float k) {
    }

    private static final float BAR_HEIGHT = 156.0F;
    /** The fall the height bar spans at least. */
    private static final double BAR_SPAN = 12.0;
    private static final float CARD_W = 216.0F;
    private static final float CARD_H = 92.0F;

    private MaceHudPainter() {
    }

    static void draw(@Nullable Reading reading, double fall, Options options) {
        float cx = HudState.width() / 2.0F;
        float cy = HudState.height() / 2.0F;
        boolean six = HudLook.six();
        boolean red = reading != null && reading.lethal() && options.lethalMark();
        int colour = red ? CombatDraw.danger() : six ? CombatDraw.accent() : 0xFFFEFEFE;
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            if (reading != null && options.ring()) {
                ring(cx, cy, reading, colour, options.k(), six);
            }
            if (options.height()) {
                height(c, cx, cy, reading, fall, colour, options, six);
            }
            if (reading != null && options.number()) {
                card(c, cx, cy, reading, red, options, six);
            }
        });
    }

    private static void ring(float cx, float cy, Reading reading, int colour, float k, boolean six) {
        float thickness = (six ? 4.0F : 3.0F) * k;
        float radius = 25.0F * k;
        float share = reading.health() <= 0.0F ? 1.0F : Math.min(1.0F, reading.damage() / reading.health());
        HudUx.arc(cx, cy + k, radius, thickness + 2.0F * k, 0.0F, 360.0F, CombatDraw.alpha(0, 0.18F));
        HudUx.arc(cx, cy, radius, thickness, 0.0F, 360.0F, CombatDraw.alpha(0xFFFFFF, 0.28F));
        HudUx.arc(cx, cy, radius, thickness, 0.0F, 360.0F * share, colour);
    }

    private static void height(Ui6Canvas c, float cx, float cy, @Nullable Reading reading, double fall, int colour,
                               Options options, boolean six) {
        float k = options.k();
        boolean marked = reading != null && options.lethalMark() && reading.killsFrom() >= 0.0;
        double reach = Math.max(fall, marked ? Math.min(64.0, reading.killsFrom()) : 0.0);
        double span = Math.max(BAR_SPAN, Math.ceil(reach / 4.0) * 4.0);
        float left = cx - 94.0F * k;
        float top = cy - 78.0F * k;
        float width = 8.0F * k;
        float height = BAR_HEIGHT * k;
        float radius = six ? 4.0F * k : 0.0F;
        c.shadow(left, top, width, height, radius, new com.mentalfrostbyte.jello.ui6.ShadowStyle(0.0F, 0.0F, 8.0F * k, 0.0F,
                CombatDraw.alpha(0, 0.35F)));
        c.roundRect(left, top, width, height, radius, CombatDraw.alpha(0x010810, 0.55F));
        float filled = height * (float) Math.min(1.0, fall / span);
        if (filled > radius * 2.0F) {
            c.roundRect(left, top + height - filled, width, filled, radius, colour);
        }
        if (marked) {
            float at = top + height - height * (float) Math.min(1.0, reading.killsFrom() / span);
            c.rect(left - 6.0F * k, at - k, 20.0F * k, 2.0F * k, CombatDraw.danger());
            CombatDraw.shadowed(c, CombatDraw.plain(), String.format(Locale.ROOT, "kills from %.0f m", reading.killsFrom()),
                    cx - 104.0F * k, at - k, 13.0F * k, 0xFFFFFFFF, Ui6Canvas.Align.RIGHT);
        }
        CombatDraw.shadowed(c, CombatDraw.bold(), String.format(Locale.ROOT, "%.1f m", fall), cx - 86.0F * k,
                top + height + 19.0F * k, 20.0F * k, 0xFFFFFFFF, Ui6Canvas.Align.RIGHT);
    }

    private static void card(Ui6Canvas c, float cx, float cy, Reading reading, boolean red, Options options, boolean six) {
        float k = options.k();
        float x = cx + 88.0F * k;
        float y = cy - 46.0F * k;
        float width = CARD_W * k;
        float height = CARD_H * k;
        if (six) {
            c.glass(x, y, width, height, 14.0F * k, Ui6Tokens.glass("dark"));
        } else {
            c.shadow(x, y, width, height, 0.0F, new com.mentalfrostbyte.jello.ui6.ShadowStyle(0.0F, 0.0F, 18.0F * k, 0.0F,
                    CombatDraw.alpha(0, 0.4F)));
            c.rect(x, y, width, height, CombatDraw.alpha(0x242424, 0.9F));
        }

        float unit = options.hearts() ? 0.5F : 1.0F;
        float left = x + 14.0F * k;
        float right = x + width - 14.0F * k;
        int dim = CombatDraw.alpha(0xFFFFFF, 0.65F);
        String damage = String.format(Locale.ROOT, "%.1f", reading.damage() * unit);
        float big = 38.0F * k;
        CombatDraw.centredOn(c, CombatDraw.bold(), damage, left, y + 31.0F * k, big, red ? CombatDraw.danger() : 0xFFFFFFFF,
                Ui6Canvas.Align.LEFT);
        CombatDraw.centredOn(c, CombatDraw.plain(), "/ " + whole(reading.health() * unit) + (options.hearts() ? " hearts" : " HP"),
                left + c.textWidth(CombatDraw.bold(), damage, big) + 6.0F * k, y + 37.0F * k, 14.0F * k, dim, Ui6Canvas.Align.LEFT);

        float row = y + 66.0F * k;
        CombatDraw.centredOn(c, CombatDraw.plain(), reading.enchantment(), left, row, 15.0F * k,
                CombatDraw.alpha(0xFFFFFF, 0.85F), Ui6Canvas.Align.LEFT);
        if (red) {
            float text = 13.0F * k;
            float tag = CombatDraw.trackedWidth(c, CombatDraw.bold(), "LETHAL", text, 0.08F) + 18.0F * k;
            float tall = 22.0F * k;
            c.roundRect(right - tag, row - tall / 2.0F, tag, tall, six ? tall / 2.0F : 0.0F, CombatDraw.danger());
            CombatDraw.tracked(c, CombatDraw.bold(), "LETHAL", right - tag / 2.0F, row, text, 0.08F, 0xFFFFFFFF, false);
        } else if (!reading.lethal()) {
            CombatDraw.centredOn(c, CombatDraw.plain(), String.format(Locale.ROOT, "leaves %.1f", (reading.health() - reading.damage()) * unit),
                    right, row, 14.0F * k, dim, Ui6Canvas.Align.RIGHT);
        }
    }

    private static String whole(float value) {
        return value == Math.floor(value) ? Integer.toString((int) value) : String.format(Locale.ROOT, "%.1f", value);
    }
}
