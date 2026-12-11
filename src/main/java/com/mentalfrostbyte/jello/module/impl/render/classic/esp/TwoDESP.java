package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

/**
 * Classic "2D Esp": projects each player's head and feet in EventRender3D (lane B's world-mode {@code worldToScreen},
 * NEEDS.md R1) and draws a bordered box plus a health bar in the HUD pass ({@code EventRender2DCustom}).
 * <p>
 * Fixes while porting (research 03 §9): the "HP" string that 1.16 built and never drew is gone, and "Show Health" now
 * gates the health bar it was meant to control (default on, so the default look is unchanged). The no-op FPS-smoothed
 * scale ({@code method16520}, always 1) is dropped.
 */
@InDevelopment
public class TwoDESP extends Module {
    public static Map<LivingEntity, double[]> field23728 = new HashMap<>();
    public static Map<LivingEntity, double[]> field23729 = new HashMap<>();

    public TwoDESP() {
        super(ModuleCategory.RENDER, "2D Esp", "You know what it is");
        this.registerSetting(new BooleanSetting("Show Health", "Shows a health bar", true));
    }

    /** Colour at {@code progress} along a multi-stop gradient (old method16516). */
    public static Color method16516(float[] fractions, Color[] colors, float progress) {
        if (fractions == null) {
            throw new IllegalArgumentException("Fractions can't be null");
        } else if (colors == null) {
            throw new IllegalArgumentException("Colours can't be null");
        } else if (fractions.length != colors.length) {
            throw new IllegalArgumentException("Fractions and colours must have equal number of elements");
        }
        int[] range = method16517(fractions, progress);
        if (range[0] >= 0 && range[0] < fractions.length && range[1] >= 0 && range[1] < fractions.length) {
            float span = fractions[range[1]] - fractions[range[0]];
            float into = progress - fractions[range[0]];
            return method16518(colors[range[0]], colors[range[1]], 1.0F - into / span);
        }
        return colors[0];
    }

    public static int[] method16517(float[] fractions, float progress) {
        int index = 0;
        while (index < fractions.length && fractions[index] <= progress) {
            index++;
        }
        if (index >= fractions.length) {
            index = fractions.length - 1;
        }
        return new int[]{index - 1, index};
    }

    public static Color method16518(Color first, Color second, double ratio) {
        float r = (float) ratio;
        float inverse = 1.0F - r;
        float[] a = first.getColorComponents(new float[3]);
        float[] b = second.getColorComponents(new float[3]);
        return new Color(
                Math.min(Math.max(a[0] * r + b[0] * inverse, 0.0F), 1.0F),
                Math.min(Math.max(a[1] * r + b[1] * inverse, 0.0F), 1.0F),
                Math.min(Math.max(a[2] * r + b[2] * inverse, 0.0F), 1.0F));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player != null && mc.level != null) {
            this.project();
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (mc.player == null) {
            return;
        }
        boolean showInvisibles = this.access().getBooleanValueFromSettingName("Show Invisibles");
        boolean showHealth = this.getBooleanValueFromSettingName("Show Health");
        RenderSystem116.pushMatrix();

        for (LivingEntity entity : field23728.keySet()) {
            double[] head = field23728.get(entity);
            double[] feet = field23729.get(entity);
            if (feet == null) {
                continue;
            }
            RenderSystem116.pushMatrix();
            if ((showInvisibles || !entity.isInvisible()) && entity instanceof Player && !(entity instanceof LocalPlayer)) {
                float top = (float) head[1];
                float bottom = (float) feet[1];
                float height = bottom - top;
                float left = (float) head[0] - height / 4.0F;
                float right = (float) feet[0] + height / 4.0F;
                if (left > right) {
                    right = left;
                    left = (float) feet[0] + height / 4.0F;
                }

                GL11.glEnable(GL11.GL_BLEND);
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                int border = mc.player.hasLineOfSight(entity) ? -65536 : -256;
                RenderUtil.method11430(left, top, right, bottom, 2.25, argb(0, 0, 0, 0), border);
                RenderUtil.method11430(left - 0.5, top - 0.5, right + 0.5, bottom + 0.5, 0.9, argb(0, 0, 0, 0), argb(0, 0, 0, 255));
                RenderUtil.method11430(left + 2.5, top + 2.5, right - 2.5, bottom - 2.5, 0.9, argb(0, 0, 0, 0), argb(0, 0, 0, 255));
                if (showHealth) {
                    RenderUtil.method11430(left - 5.0F, top - 1.0F, left - 1.0F, bottom, 1.0, argb(0, 0, 0, 100), argb(0, 0, 0, 255));
                    float health = entity.getHealth();
                    Color color = method16516(new float[]{0.0F, 0.5F, 1.0F}, new Color[]{Color.RED, Color.YELLOW, Color.GREEN},
                            health * 5.0F * 0.01F).brighter();
                    float barTop = bottom + (top - bottom) * health * 5.0F * 0.01F;
                    RenderUtil.drawRect(left - 4.0F, bottom - 1.0F, left - 2.0F, barTop, color.getRGB());
                }
            }

            RenderSystem116.popMatrix();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem116.popMatrix();
    }

    /** Old method16519: screen positions of each player's head (+0.2 above the box) and feet. */
    private void project() {
        double camX = WorldRender.cameraPos().x;
        double camY = WorldRender.cameraPos().y;
        double camZ = WorldRender.cameraPos().z;
        field23728.clear();
        field23729.clear();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Player player && !(entity instanceof LocalPlayer)) {
                double y = WorldRender.lerpY(player) - camY + player.getBbHeight() + 0.2;
                double x = WorldRender.lerpX(player) - camX;
                double z = WorldRender.lerpZ(player) - camZ;
                double[] head = RenderUtil.worldToScreen(x, y, z);
                double[] above = RenderUtil.worldToScreen(x, y + 1.0, z);
                if (head == null || above == null) {
                    continue;
                }
                double scale = Math.abs(above[1] - head[1]);
                if (head[2] >= 0.0 && head[2] < 1.0) {
                    field23728.put(player, new double[]{head[0], head[1], scale, head[2]});
                    // Old: lastTickPosY + (posY - 2.2 - (lastTickPosY - 2.2)) * pt - camY; the 2.2s cancel: the feet.
                    double[] feet = RenderUtil.worldToScreen(x, WorldRender.lerpY(player) - camY, z);
                    if (feet != null) {
                        field23729.put(player, new double[]{feet[0], feet[1], scale, feet[2]});
                    }
                }
            }
        }
    }

    private static int argb(int red, int green, int blue, int alpha) {
        return alpha << 24 | red << 16 | green << 8 | blue;
    }
}
