package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/** Draws the damage numbers of {@link DamageNumbers} from their screen places (window pixels). */
final class DamageNumberPainter {
    /**
     * @param x     where the hit is on screen
     * @param life  0 to 1 of the time the number stays
     * @param age   seconds since the hit
     */
    record Placed(float x, float y, float amount, boolean crit, float life, float age, int side) {
    }

    record Combo(float x, float y, int count, float total, float life) {
    }

    private static final float WHITE_SIX = 34.0F;
    private static final float WHITE_FIVE = 32.0F;
    private static final float CRIT_SIX = 46.0F;
    private static final float CRIT_FIVE = 42.0F;
    /** Window pixels a number climbs each second at rise speed 1. */
    private static final float RISE = 100.0F;
    private static final int PALE_SPARK = 0xFFFFE1A8;

    private DamageNumberPainter() {
    }

    static void draw(List<Placed> numbers, @Nullable Combo combo, String crits, float riseSpeed, float k) {
        boolean six = HudLook.six();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            // oldest first, so the newest is on top
            for (Placed number : numbers) {
                draw(c, number, crits, riseSpeed, k, six);
            }
            if (combo != null) {
                combo(c, combo, k, six);
            }
        });
    }

    private static float fade(float life) {
        return life < 0.3F ? 1.0F : Math.max(0.0F, 1.0F - (life - 0.3F) / 0.7F * 0.85F);
    }

    private static void draw(Ui6Canvas c, Placed number, String crits, float riseSpeed, float k, boolean six) {
        float alpha = fade(number.life());
        float x = number.x() + number.side() * (46.0F + 30.0F * number.life()) * k;
        float y = number.y() - (20.0F + RISE * riseSpeed * number.age()) * k;
        boolean gold = number.crit() && !"Off".equals(crits);
        boolean burst = gold && "Burst".equals(crits);
        float base = gold ? six ? CRIT_SIX : CRIT_FIVE : six ? WHITE_SIX : WHITE_FIVE;
        float size = base * k * (1.0F - 0.3F * number.life());
        Ui6Font font = six || gold ? CombatDraw.bold() : CombatDraw.plain();
        int color = CombatDraw.alpha(gold ? CombatDraw.warning() : 0xFFFFFF, alpha);
        float ratio = size / (base * k);
        if (burst && six) {
            HudUx.glow(x, y, 65.0F * k * ratio, 45.0F * k * ratio, CombatDraw.alpha(CombatDraw.warning(), 0.42F * alpha));
        }
        CombatDraw.shadowed(c, font, String.format(Locale.ROOT, "%.1f", number.amount()), x, y, size, color, Ui6Canvas.Align.CENTER);
        if (!burst) {
            return;
        }
        if (six) {
            float s = k * ratio;
            spark(c, x - 49.0F * s, y - 14.0F * s, 9.0F * s, CombatDraw.alpha(CombatDraw.warning(), alpha));
            spark(c, x + 51.0F * s, y - 31.0F * s, 6.0F * s, CombatDraw.alpha(PALE_SPARK, alpha));
            spark(c, x + 57.0F * s, y + 24.0F * s, 4.0F * s, CombatDraw.alpha(CombatDraw.warning(), alpha));
        } else {
            CombatDraw.tracked(c, CombatDraw.bold(), "CRIT", x, y + size * 0.66F, 13.0F * k, 0.14F, color, true);
        }
    }

    /** A four-pointed star: four slim triangles meeting in the middle. */
    private static void spark(Ui6Canvas c, float cx, float cy, float r, int color) {
        float waist = r * 0.3F;
        c.triangle(cx, cy - r, cx + waist, cy, cx - waist, cy, 0.2F, color);
        c.triangle(cx, cy + r, cx - waist, cy, cx + waist, cy, 0.2F, color);
        c.triangle(cx - r, cy, cx, cy - waist, cx, cy + waist, 0.2F, color);
        c.triangle(cx + r, cy, cx, cy + waist, cx, cy - waist, 0.2F, color);
    }

    private static void combo(Ui6Canvas c, Combo combo, float k, boolean six) {
        float alpha = fade(combo.life());
        float left = combo.x() + 92.0F * k;
        float middle = combo.y() - 52.0F * k;
        String count = "×" + combo.count();
        String total = String.format(Locale.ROOT, "%.1f", combo.total());
        int white = CombatDraw.alpha(0xFFFFFF, alpha);
        if (!six) {
            CombatDraw.shadowed(c, CombatDraw.plain(), count + "   " + total, left + 2.0F * k, middle, 20.0F * k, white,
                    Ui6Canvas.Align.LEFT);
            return;
        }
        String text = total + " combo";
        float countSize = 15.0F * k;
        float textSize = 16.0F * k;
        float pill = Math.max(30.0F * k, c.textWidth(CombatDraw.bold(), count, countSize) + 14.0F * k);
        float width = 8.0F * k + pill + 9.0F * k + c.textWidth(CombatDraw.plain(), text, textSize) + 14.0F * k;
        float height = 36.0F * k;
        c.push();
        c.opacity(alpha);
        c.glass(left, middle - height / 2.0F, width, height, height / 2.0F, Ui6Tokens.glass("dark"));
        float pillHeight = 24.0F * k;
        c.roundRect(left + 8.0F * k, middle - pillHeight / 2.0F, pill, pillHeight, pillHeight / 2.0F, CombatDraw.accent());
        CombatDraw.centredOn(c, CombatDraw.bold(), count, left + 8.0F * k + pill / 2.0F, middle, countSize, 0xFFFFFFFF,
                Ui6Canvas.Align.CENTER);
        CombatDraw.centredOn(c, CombatDraw.plain(), text, left + 8.0F * k + pill + 9.0F * k, middle, textSize, 0xFFFFFFFF,
                Ui6Canvas.Align.LEFT);
        c.pop();
    }
}
