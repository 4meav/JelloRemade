package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.newdawn.slick.TrueTypeFont;

/**
 * {@code pathing.arrow}: in guide mode (no Baritone), an arrow turned toward the goal relative to where the camera
 * faces, with the distance under it.
 */
final class GuideArrowElement implements SigmaHudElement {
    private static final int WIDTH = 64;
    private static final int HEIGHT = 62;

    @Override
    public String id() {
        return "pathing.arrow";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.CENTER;
    }

    @Override
    public Size size() {
        return new Size(WIDTH, HEIGHT);
    }

    @Override
    public boolean isVisible() {
        PathStatus status = PathingService.get().status();
        return status.state() == PathStatus.State.GUIDING || status.isActive() && "Guide".equals(status.process());
    }

    @Override
    public void render(float partialTicks) {
        PathStatus status = PathingService.get().status();
        Minecraft mc = Minecraft.getInstance();
        float relative = 0.0F;
        if (status.goalPos() != null && mc.player != null) {
            relative = relativeYaw(mc.gameRenderer.mainCamera().position(), status.goalPos(), mc.gameRenderer.mainCamera().yRot());
        }
        float cx = WIDTH / 2.0F;
        float cy = 22.0F;
        RenderSystem116.enableBlend();
        RenderSystem116.disableTexture();
        RenderSystem116.blendFuncSeparate(770, 771, 1, 0);
        GL11.glPushMatrix();
        GL11.glTranslatef(cx, cy, 0.0F);
        GL11.glRotatef(relative, 0.0F, 0.0F, 1.0F);
        // soft shadow, then the arrow
        drawArrow(1.2F, 0.0F, 0.0F, 0.0F, 0.25F);
        drawArrow(1.0F, 1.0F, 1.0F, 1.0F, 0.95F);
        GL11.glPopMatrix();
        RenderSystem116.enableTexture();
        RenderSystem116.disableBlend();

        TrueTypeFont font = ResourceRegistry.JelloLightFont14;
        String distance = PathingHud.distance(status.distance());
        RenderUtil.drawString(font, cx - font.getWidth(distance) / 2.0F, HEIGHT - font.getHeight(distance) - 2, distance,
                RenderUtil.applyAlpha(-1, 0.8F));
    }

    private static void drawArrow(float scale, float r, float g, float b, float a) {
        GL11.glColor4f(r, g, b, a);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex2f(0.0F, -16.0F * scale);
        GL11.glVertex2f(11.0F * scale, 12.0F * scale);
        GL11.glVertex2f(0.0F, 5.0F * scale);
        GL11.glVertex2f(0.0F, -16.0F * scale);
        GL11.glVertex2f(0.0F, 5.0F * scale);
        GL11.glVertex2f(-11.0F * scale, 12.0F * scale);
        GL11.glEnd();
    }

    /** Degrees to turn clockwise from the view direction to face {@code goal}; 0 = straight ahead. */
    static float relativeYaw(Vec3 eye, BlockPos goal, float viewYaw) {
        double dx = goal.getX() + 0.5 - eye.x;
        double dz = goal.getZ() + 0.5 - eye.z;
        float goalYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees(goalYaw - viewYaw);
    }
}
