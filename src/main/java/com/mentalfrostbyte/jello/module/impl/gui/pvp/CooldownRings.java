package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.pvp.Cooldowns.Cooling;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;

import java.util.List;

/**
 * The cooldown rings right of the hotbar. They keep their pixel size; where they sit follows the vanilla hotbar at any
 * GUI scale, past the off-hand slot or the attack indicator when those are on that side.
 */
final class CooldownRings {
    private static final float SIZE = 44.0F;
    private static final float STEP = 52.0F;
    private static final float GAP = 12.0F;

    private CooldownRings() {
    }

    static void draw(List<Cooling> list, boolean rings, float k) {
        Minecraft mc = Minecraft.getInstance();
        int guiWidth = mc.getWindow().getGuiScaledWidth();
        if (guiWidth <= 0) {
            return;
        }
        // window pixels per GUI unit
        float gui = (float) HudState.width() / guiWidth;
        float right = guiWidth / 2.0F + 91.0F;
        boolean leftHanded = mc.player.getMainArm() == HumanoidArm.LEFT;
        if (leftHanded && !mc.player.getOffhandItem().isEmpty()) {
            right += 29.0F;
        } else if (!leftHanded && mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR
                && mc.player.getAttackStrengthScale(0.0F) < 1.0F) {
            right += 24.0F;
        }
        float left = right * gui + GAP * k;
        float cy = HudState.height() - Math.max((SIZE / 2.0F + 2.0F) * k, 11.0F * gui + 2.0F);
        float size = SIZE * k;
        boolean six = HudLook.six();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            float cx = left + size / 2.0F;
            for (Cooling row : list) {
                if (six) {
                    c.glass(cx - size / 2.0F, cy - size / 2.0F, size, size, size / 2.0F, Ui6Tokens.glass("dark"));
                } else {
                    c.circle(cx, cy, size / 2.0F, CombatDraw.alpha(0x010101, 0.5F));
                }
                if (rings) {
                    float thickness = (six ? 3.0F : 2.0F) * k;
                    HudUx.arc(cx, cy, 19.5F * k, thickness, 0.0F, 360.0F, CombatDraw.alpha(0xFFFFFF, 0.2F));
                    HudUx.arc(cx, cy, 19.5F * k, thickness, 0.0F, 360.0F * row.served(), six ? CombatDraw.accent() : 0xFFFEFEFE);
                }
                HudUx.item(row.icon(), cx - 12.0F * k, cy - 12.0F * k, 24.0F * k);
                CombatDraw.shadowed(c, six ? CombatDraw.bold() : CombatDraw.plain(), row.time(), cx,
                        cy - size / 2.0F - 14.0F * k, 15.0F * k, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
                cx += STEP * k;
            }
        });
    }
}
