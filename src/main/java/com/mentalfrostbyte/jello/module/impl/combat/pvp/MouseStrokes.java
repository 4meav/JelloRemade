package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.awt.Color;

/**
 * Badlion-style mouse movement indicator: a dot that leans the way you turn the camera and eases back to the centre,
 * with a short fading trail. Read from the change of your view angles between frames.
 */
public class MouseStrokes extends Module {
    private static final int SIZE = 64;
    private static final int TRAIL = 10;

    private final float[] trailX = new float[TRAIL];
    private final float[] trailY = new float[TRAIL];
    private float lastYaw;
    private float lastPitch;
    private boolean hasLast;
    private float dotX;
    private float dotY;

    public MouseStrokes() {
        super(ModuleCategory.GUI, "Mouse Strokes", "Shows how you move your mouse");
        HudRegistry.register(new Element());
    }

    private final class Element implements HudColumn.Member {
        @Override
        public String id() {
            return "pvp.mousestrokes";
        }

        @Override
        public String displayName() {
            return "Mouse Strokes";
        }

        @Override
        public Size size() {
            return new Size(SIZE, SIZE);
        }

        @Override
        public boolean isVisible() {
            return MouseStrokes.this.isEnabled();
        }

        @Override
        public void render(float partialTicks) {
            MouseStrokes.this.draw();
        }
    }

    private void draw() {
        LocalPlayer player = Minecraft.getInstance().player;
        float half = SIZE / 2.0F;
        if (player != null) {
            if (this.hasLast) {
                float dyaw = Mth.wrapDegrees(player.getYRot() - this.lastYaw);
                float dpitch = player.getXRot() - this.lastPitch;
                this.dotX += (Mth.clamp(dyaw * 3.0F, -half + 8.0F, half - 8.0F) - this.dotX) * 0.5F;
                this.dotY += (Mth.clamp(dpitch * 3.0F, -half + 8.0F, half - 8.0F) - this.dotY) * 0.5F;
            }
            this.lastYaw = player.getYRot();
            this.lastPitch = player.getXRot();
            this.hasLast = true;
        }
        this.dotX *= 0.85F;
        this.dotY *= 0.85F;
        System.arraycopy(this.trailX, 1, this.trailX, 0, TRAIL - 1);
        System.arraycopy(this.trailY, 1, this.trailY, 0, TRAIL - 1);
        this.trailX[TRAIL - 1] = this.dotX;
        this.trailY[TRAIL - 1] = this.dotY;

        RenderUtil.drawRoundedRect(0.0F, 0.0F, SIZE, SIZE, 10.0F, 1.0F);
        RenderUtil.drawRoundedRect(0.0F, 0.0F, SIZE, SIZE, new Color(0.14F, 0.14F, 0.14F, 0.93F).getRGB());
        int guide = RenderUtil.applyAlpha(-1, 0.12F);
        RenderUtil.drawRect(half - 0.5F, 6.0F, half + 0.5F, SIZE - 6.0F, guide);
        RenderUtil.drawRect(6.0F, half - 0.5F, SIZE - 6.0F, half + 0.5F, guide);
        for (int i = 0; i < TRAIL - 1; i++) {
            float fade = (i + 1) / (float) TRAIL;
            RenderUtil.drawCircle(half + this.trailX[i], half + this.trailY[i], 4.0F + 4.0F * fade, RenderUtil.applyAlpha(-1, 0.35F * fade));
        }
        RenderUtil.drawCircle(half + this.dotX, half + this.dotY, 9.0F, -1);
    }
}
