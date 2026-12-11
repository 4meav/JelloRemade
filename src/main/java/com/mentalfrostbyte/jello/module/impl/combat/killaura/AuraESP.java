package com.mentalfrostbyte.jello.module.impl.combat.killaura;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;

/**
 * KillAura's target ring: a ring of radius 0.6 that bobs from the feet to 0.4 above the head every 1.8 s, with a
 * vertical alpha gradient strip and a 2.2-px outline. Drawn inside {@code EventRender3D}.
 * <p>
 * Ported verbatim onto the compat GL layer; it needs lane B's 3D world mode (see prep/m1/NEEDS.md). Changes:
 * <ul>
 *     <li>Partial ticks come from the {@code DeltaTracker}; the camera position from {@code mainCamera()}.</li>
 *     <li>The alpha factor: upstream passed {@code Animation.getDuration()} (250), so {@code glColor4f} clamped the
 *     gradient top to 1 and the fade-out never showed. The clamp is now explicit, which keeps the old look on a
 *     backend that does not clamp.</li>
 * </ul>
 */
public class AuraESP {
    public static Minecraft mc = Minecraft.getInstance();
    public final KillAura killauraMod;

    public AuraESP(KillAura killaura) {
        this.killauraMod = killaura;
    }

    public void renderEsp(Entity entity) {
        Animation animation = this.killauraMod.entityAnimation.get(entity);
        if (animation == null) {
            return;
        }

        GL11.glPushMatrix();
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(32925); // GL_MULTISAMPLE
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(1.4F);

        float partialTicks = entity.isAlive() ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 0.0F;
        Vec3 position = entity.getPosition(partialTicks);
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        GL11.glTranslated(position.x, position.y, position.z);
        GL11.glTranslated(-camera.x, -camera.y, -camera.z);

        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glAlphaFunc(GL11.GL_ALWAYS, 0.0F);

        short period = 1800;
        float progress = (float) (System.currentTimeMillis() % (long) period) / (float) period;
        boolean descending = progress > 0.5F;
        progress = !descending ? progress * 2.0F : 1.0F - progress * 2.0F % 1.0F;
        GL11.glTranslatef(0.0F, (entity.getBbHeight() + 0.4F) * progress, 0.0F);
        float sine = (float) Math.sin((double) progress * Math.PI);
        this.drawRing(descending, 0.45F * sine, 0.6F, 0.35F * sine, animation.getDuration());

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(32925);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glPopMatrix();
    }

    /**
     * @param descending which edge of the strip is opaque
     * @param height     strip height
     * @param radius     ring radius
     * @param alpha      base alpha
     * @param alphaScale alpha multiplier (see the class note)
     */
    public void drawRing(boolean descending, float height, float radius, float alpha, float alphaScale) {
        RenderSystem116.shadeModel(GL11.GL_SMOOTH);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        int step = (int) (360.0F / (40.0F * radius));
        Color color = new Color(this.killauraMod.parseSettingValueToIntBySettingName("ESP Color"));
        float red = (float) color.getRed() / 255.0F;
        float green = (float) color.getGreen() / 255.0F;
        float blue = (float) color.getBlue() / 255.0F;
        float stripAlpha = Math.min(1.0F, alpha * alphaScale);

        for (int angle = 0; angle <= 360 + step; angle += step) {
            int a = angle > 360 ? 0 : angle;
            double x = Math.sin((double) a * Math.PI / 180.0) * (double) radius;
            double z = Math.cos((double) a * Math.PI / 180.0) * (double) radius;
            GL11.glColor4f(red, green, blue, !descending ? 0.0F : stripAlpha);
            GL11.glVertex3d(x, 0.0, z);
            GL11.glColor4f(red, green, blue, descending ? 0.0F : stripAlpha);
            GL11.glVertex3d(x, height, z);
        }

        GL11.glEnd();
        GL11.glLineWidth(2.2F);
        GL11.glBegin(GL11.GL_LINE_STRIP);

        float lineAlpha = Math.min(1.0F, (0.5F + 0.5F * alpha) * alphaScale);
        for (int angle = 0; angle <= 360 + step; angle += step) {
            int a = angle > 360 ? 0 : angle;
            double x = Math.sin((double) a * Math.PI / 180.0) * (double) radius;
            double z = Math.cos((double) a * Math.PI / 180.0) * (double) radius;
            GL11.glColor4f(red, green, blue, lineAlpha);
            GL11.glVertex3d(x, !descending ? (double) height : 0.0, z);
        }

        GL11.glEnd();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        RenderSystem116.shadeModel(GL11.GL_FLAT);
    }
}
