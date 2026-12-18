package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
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

    private static final float WHITE_FIVE = 32.0F;
    private static final float CRIT_FIVE = 42.0F;
    /** Window pixels a number climbs each second at rise speed 1. */
    private static final float RISE = 100.0F;

    private DamageNumberPainter() {
    }

    static void draw(List<Placed> numbers, @Nullable Combo combo, String crits, float riseSpeed, float k) {
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            // oldest first, so the newest is on top
            for (Placed number : numbers) {
                draw(c, number, crits, riseSpeed, k);
            }
            if (combo != null) {
                combo(c, combo, k);
            }
        });
    }

    private static float fade(float life) {
        return life < 0.3F ? 1.0F : Math.max(0.0F, 1.0F - (life - 0.3F) / 0.7F * 0.85F);
    }

    private static void draw(Ui6Canvas c, Placed number, String crits, float riseSpeed, float k) {
        float alpha = fade(number.life());
        float x = number.x() + number.side() * (46.0F + 30.0F * number.life()) * k;
        float y = number.y() - (20.0F + RISE * riseSpeed * number.age()) * k;
        boolean gold = number.crit() && !"Off".equals(crits);
        boolean burst = gold && "Burst".equals(crits);
        float base = gold ? CRIT_FIVE : WHITE_FIVE;
        float size = base * k * (1.0F - 0.3F * number.life());
        Ui6Font font = gold ? CombatDraw.bold() : CombatDraw.plain();
        int color = CombatDraw.alpha(gold ? CombatDraw.warning() : 0xFFFFFF, alpha);
        CombatDraw.shadowed(c, font, String.format(Locale.ROOT, "%.1f", number.amount()), x, y, size, color, Ui6Canvas.Align.CENTER);
        if (!burst) {
            return;
        }
        CombatDraw.tracked(c, CombatDraw.bold(), JelloText.t("modtext.damagenumbers.crit", "CRIT"), x, y + size * 0.66F, 13.0F * k, 0.14F, color, true);
    }

    private static void combo(Ui6Canvas c, Combo combo, float k) {
        float alpha = fade(combo.life());
        float left = combo.x() + 92.0F * k;
        float middle = combo.y() - 52.0F * k;
        String count = "×" + combo.count();
        String total = String.format(Locale.ROOT, "%.1f", combo.total());
        int white = CombatDraw.alpha(0xFFFFFF, alpha);
        CombatDraw.shadowed(c, CombatDraw.plain(), count + "   " + total, left + 2.0F * k, middle, 20.0F * k, white,
                Ui6Canvas.Align.LEFT);
    }
}
