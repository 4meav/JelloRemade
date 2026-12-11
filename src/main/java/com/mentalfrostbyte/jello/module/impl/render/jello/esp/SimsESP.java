package com.mentalfrostbyte.jello.module.impl.render.jello.esp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;

/**
 * Jello "Sims" ESP: a spinning, bobbing green plumbob over each player. Ported verbatim on lane B's GL11 world mode
 * (16 TRIANGLE_FAN triangles under glRotate).
 */
@InDevelopment
public class SimsESP extends Module {
    private static final Color[] COLORS = new Color[]{
            new Color(136, 217, 72),
            new Color(124, 189, 72),
            new Color(103, 181, 75),
            new Color(136, 217, 72),
            new Color(124, 189, 72),
            new Color(103, 181, 75),
            new Color(136, 217, 72),
            new Color(103, 181, 75)
    };

    public SimsESP() {
        super(ModuleCategory.RENDER, "Sims", "You know what it is");
    }

    /** Old method16214: upper half (8 faces), then the lower half darkened by 0.2. */
    public static void drawPlumbob() {
        for (int angle = 0; angle <= 315; angle += 45) {
            GL11.glPushMatrix();
            GL11.glRotatef((float) angle, 0.0F, 1.0F, 0.0F);
            Color color = COLORS[angle / 45];
            drawFace(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F);
            GL11.glPopMatrix();
        }

        GL11.glRotatef(180.0F, 0.0F, 1.0F, 0.0F);

        for (int angle = 0; angle <= 315; angle += 45) {
            GL11.glPushMatrix();
            GL11.glRotatef((float) angle, 0.0F, 1.0F, 0.0F);
            GL11.glRotatef(180.0F, 1.0F, 0.0F, 0.0F);
            Color color = new Color(RenderUtil.method17691(COLORS[angle / 45].getRGB(), 0.2F), false);
            drawFace(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F);
            GL11.glPopMatrix();
        }
    }

    /** Old method16215 (the glNormal3f call is a lighting-only no-op and was dropped). */
    public static void drawFace(float red, float green, float blue) {
        GL11.glColor3f(red, green, blue);
        GL11.glTranslatef(0.0F, 0.0F, 0.25F);
        GL11.glRotated(-30.0, 1.0, 0.0, 0.0);
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        GL11.glVertex2f(0.0F, 0.5F);
        GL11.glVertex2f(-0.105F, 0.0F);
        GL11.glVertex2f(0.105F, 0.0F);
        GL11.glEnd();
    }

    /** Old method16216. */
    public static void drawAt(double x, double y, double z, Entity entity) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glPushMatrix();
        GL11.glTranslated(
                x - WorldRender.cameraPos().x,
                y - WorldRender.cameraPos().y,
                z - WorldRender.cameraPos().z);
        GL11.glRotated(entity.tickCount % 180 * 2, 0.0, -1.0, 0.0);
        float bob = (float) (entity.tickCount % 100 - 50);
        if (bob < 0.0F) {
            bob *= -1.0F;
        }

        GL11.glTranslated(0.0, 0.7F + bob / 500.0F, 0.0);
        drawPlumbob();
        GL11.glPopMatrix();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        for (Player player : BlockUtil.sortPlayersFarthestFirst(CombatUtil.getAllPlayersInWorld())) {
            if (player != mc.player && !EspTargets.isBot(player)) {
                drawAt(WorldRender.lerpX(player), WorldRender.lerpY(player) + player.getBbHeight(), WorldRender.lerpZ(player), player);
            }
        }
    }
}
