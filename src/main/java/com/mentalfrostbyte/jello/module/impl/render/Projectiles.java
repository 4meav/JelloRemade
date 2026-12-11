package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.projectiles.FloatVector4;
import com.mentalfrostbyte.jello.module.impl.render.projectiles.ProjectileItems;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.PendingRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Trajectories (display name was "Projectiles"; Meteor parity rename; the legacy name keeps old configs). Jello-only, as before.
 * <p>
 * The look is ported verbatim on lane B's world mode (R1): a 10 px black α .05 line under a 2 px white α .75 line,
 * both fading in from the hand, then a box on a hit entity or a flat square on the hit block face. The simulation
 * itself is fixed and extended in {@link ProjectileItems} (per-type gravity, crossbow, wind charge).
 */
@InDevelopment
public class Projectiles extends Module {
    public FloatVector4 rotationX = new FloatVector4(0.0F, 0.0F, 0.0F);
    public FloatVector4 rotationY = new FloatVector4(0.0F, 0.0F, 0.0F);

    public Projectiles() {
        super(ModuleCategory.RENDER, "Trajectories", "Predict the path of a projectile");
        this.addLegacyName("Projectiles");
        this.setAvailableOnClassic(false);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        ItemStack stack = mc.player.getMainHandItem();
        ProjectileItems projectile = ProjectileItems.getProjectileThingyForItem(stack.getItem());
        if (projectile == null) {
            return;
        }
        List<Vec3> path = projectile.getTraceThings(stack);
        if (path.isEmpty()) {
            return;
        }

        // The line starts at the hand: offset 25° right of the view, half the player's size, fading to 0 at the end.
        float handYaw = (float) Math.toRadians(mc.player.getYRot() - 25.0F);
        double handY = 0.2F;
        double halfSize = mc.player.getBoundingBox().getSize() / 2.0;
        double handX = (double) Mth.cos(handYaw) * halfSize;
        double handZ = (double) Mth.sin(handYaw) * halfSize;
        Vec3 cam = WorldRender.cameraPos();

        GL11.glPushMatrix();
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GL11.glDepthMask(false);
        GL11.glAlphaFunc(519, 0.0F);

        this.drawPath(path, cam, handX, handY, handZ, 10.0F, 0.0F, 0.05F);
        this.drawPath(path, cam, handX, handY, handZ, 2.0F * SigmaFrame.scaleFactor, 1.0F, 0.75F);

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        if (projectile.rayTraceResult == null) {
            if (projectile.hit != null) {
                BoundingBox box = hitBox(projectile.hit, cam);
                PendingRender.render3DColoredBox(box, RenderUtil.applyAlpha(ClientColors.DARK_BLUE_GREY.getColor(), 0.1F));
                PendingRender.renderWireframeBox(box, RenderUtil.applyAlpha(ClientColors.DARK_BLUE_GREY.getColor(), 0.1F));
            }
        } else {
            GL11.glPushMatrix();
            GL11.glTranslated(projectile.traceX - cam.x, projectile.traceY - cam.y, projectile.traceZ - cam.z);
            BlockPos face = BlockPos.ZERO.relative(projectile.rayTraceResult.getDirection());
            GL11.glRotatef(45.0F,
                    this.rotationX.interpolateX((float) face.getX()),
                    this.rotationX.interpolateY((float) (-face.getY())),
                    this.rotationX.interpolateZ((float) face.getZ()));
            GL11.glRotatef(90.0F,
                    this.rotationY.interpolateX((float) face.getZ()),
                    this.rotationY.interpolateY((float) face.getY()),
                    this.rotationY.interpolateZ((float) (-face.getX())));
            GL11.glTranslatef(-0.5F, 0.0F, -0.5F);
            BoundingBox square = new BoundingBox(0.0, 0.0, 0.0, 1.0, 0.0, 1.0);
            PendingRender.render3DColoredBox(square, RenderUtil.applyAlpha(ClientColors.PALE_ORANGE.getColor(), 0.1F));
            PendingRender.renderWireframeBox(square, RenderUtil.applyAlpha(ClientColors.PALE_ORANGE.getColor(), 0.1F));
            GL11.glPopMatrix();
        }

        GL11.glColor3f(1.0F, 1.0F, 1.0F);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDepthMask(true);
        GL11.glPopMatrix();
    }

    /** One LINE_STRIP pass; the hand offset shrinks to 0 along the path, the first point is transparent. */
    private void drawPath(List<Vec3> path, Vec3 cam, double handX, double handY, double handZ, float width, float gray, float alpha) {
        GL11.glLineWidth(width);
        GL11.glBegin(GL11.GL_LINE_STRIP);
        for (int i = 0; i < path.size(); i++) {
            Vec3 point = path.get(i);
            float progress = (float) (i + 1) / (float) path.size();
            double offsetX = handX - progress * handX;
            double offsetZ = handZ - progress * handZ;
            double offsetY = handY - progress * handY;
            GL11.glColor4f(gray, gray, gray, alpha * (float) Math.min(1, i));
            GL11.glVertex3d(point.x - cam.x - offsetX, point.y - cam.y - offsetY, point.z - cam.z - offsetZ);
        }
        GL11.glEnd();
    }

    private static BoundingBox hitBox(Entity hit, Vec3 cam) {
        double x = WorldRender.lerpX(hit) - cam.x;
        double y = WorldRender.lerpY(hit) - cam.y;
        double z = WorldRender.lerpZ(hit) - cam.z;
        double halfWidth = hit.getBbWidth() / 2.0F + 0.2F;
        double height = hit.getBbHeight() + 0.1F;
        return new BoundingBox(x - halfWidth, y, z - halfWidth, x + halfWidth, y + height, z + halfWidth);
    }
}
