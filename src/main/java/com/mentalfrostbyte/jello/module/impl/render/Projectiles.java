package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.projectiles.FloatVector4;
import com.mentalfrostbyte.jello.module.impl.render.projectiles.ProjectileItems;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldShapes;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Projectiles, its 1.16 name ("Trajectories", the Meteor name it had for a while, is a legacy name, so configs saved
 * under it still load). Jello-only, as before.
 * <p>
 * The look is ported verbatim on lane B's world mode (R1): a 10 px black α .05 line under a 2 px white α .75 line,
 * both fading in from the hand, then a box on a hit entity or a flat square on the hit block face. The simulation
 * itself is fixed and extended in {@link ProjectileItems} (per-type gravity, crossbow, wind charge).
 * <p>Beta 5: "Others" (off by default) also draws the rest of the flight of other players' ender pearls and arrows
 * (tridents too) while they are in the air, in the same look, from the projectile itself.
 */
public class Projectiles extends Module {
    public FloatVector4 rotationX = new FloatVector4(0.0F, 0.0F, 0.0F);
    public FloatVector4 rotationY = new FloatVector4(0.0F, 0.0F, 0.0F);

    public Projectiles() {
        super(ModuleCategory.RENDER, "Projectiles", "Predict the path of a projectile");
        this.addLegacyName("Trajectories");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Others", JelloText.t("module.projectiles.others",
                "Also show where other players' ender pearls and arrows will land"), false));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.drawHeld();
        if (this.getBooleanValueFromSettingName("Others")) {
            this.drawOthers();
        }
    }

    /** Other players' pearls and arrows in flight, each from where it is now. */
    private void drawOthers() {
        for (Entity entity : mc.level.entitiesForRendering()) {
            ProjectileItems type = entity instanceof ThrownEnderpearl ? ProjectileItems.ENDER_PEARL
                    : entity instanceof AbstractArrow ? ProjectileItems.BOW : null;
            if (type == null || !(((Projectile) entity).getOwner() instanceof Player owner) || owner == mc.player
                    || entity.getDeltaMovement().lengthSqr() < 0.01) {
                continue; // not one of these, not a player's, or stuck in the ground
            }
            List<Vec3> path = type.trace((Projectile) entity);
            if (path.size() > 1) {
                this.drawFlight(type, path, 0.0, 0.0, 0.0, new FloatVector4(0.0F, 0.0F, 0.0F, 1.0F),
                        new FloatVector4(0.0F, 0.0F, 0.0F, 1.0F));
            }
        }
    }

    private void drawHeld() {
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
        this.drawFlight(projectile, path, handX, handY, handZ, this.rotationX, this.rotationY);
    }

    /**
     * The path, faded in from the hand offset, then a box on the hit entity or a square on the hit face (its tilt eased
     * through {@code rotationX}/{@code rotationY}).
     */
    private void drawFlight(ProjectileItems projectile, List<Vec3> path, double handX, double handY, double handZ,
            FloatVector4 rotationX, FloatVector4 rotationY) {
        Vec3 cam = WorldRender.cameraPos();

        try (Ui6World world = Ui6World.begin()) {
            this.drawPath(world, path, cam, handX, handY, handZ, 10.0F, 0.0F, 0.05F);
            this.drawPath(world, path, cam, handX, handY, handZ, 2.0F * SigmaFrame.scaleFactor, 1.0F, 0.75F);

            world.lineWidth(2.8F);
            if (projectile.rayTraceResult == null) {
                if (projectile.hit != null) {
                    AABB box = hitBox(projectile.hit, cam);
                    world.box(box, RenderUtil.applyAlpha(ClientColors.DARK_BLUE_GREY.getColor(), 0.1F));
                    world.wireBox(box, RenderUtil.applyAlpha(ClientColors.DARK_BLUE_GREY.getColor(), 0.1F));
                }
            } else {
                Matrix4f side = new Matrix4f().translate((float) (projectile.traceX - cam.x),
                        (float) (projectile.traceY - cam.y), (float) (projectile.traceZ - cam.z));
                BlockPos face = BlockPos.ZERO.relative(projectile.rayTraceResult.getDirection());
                WorldShapes.rotate(side, 45.0F,
                        rotationX.interpolateX((float) face.getX()),
                        rotationX.interpolateY((float) (-face.getY())),
                        rotationX.interpolateZ((float) face.getZ()));
                WorldShapes.rotate(side, 90.0F,
                        rotationY.interpolateX((float) face.getZ()),
                        rotationY.interpolateY((float) face.getY()),
                        rotationY.interpolateZ((float) (-face.getX())));
                side.translate(-0.5F, 0.0F, -0.5F);
                AABB square = new AABB(0.0, 0.0, 0.0, 1.0, 0.0, 1.0);
                WorldShapes.box(world, side, square, RenderUtil.applyAlpha(ClientColors.PALE_ORANGE.getColor(), 0.1F));
                WorldShapes.wireBox(world, side, square, RenderUtil.applyAlpha(ClientColors.PALE_ORANGE.getColor(), 0.1F));
            }
        }
    }

    /** One LINE_STRIP pass; the hand offset shrinks to 0 along the path, the first point is transparent. */
    private void drawPath(Ui6World world, List<Vec3> path, Vec3 cam, double handX, double handY, double handZ, float width, float gray, float alpha) {
        world.lineWidth(width).start(Ui6World.Mode.LINE_STRIP);
        int rgb = Math.round(gray * 255.0F) * 0x010101;
        for (int i = 0; i < path.size(); i++) {
            Vec3 point = path.get(i);
            float progress = (float) (i + 1) / (float) path.size();
            double offsetX = handX - progress * handX;
            double offsetZ = handZ - progress * handZ;
            double offsetY = handY - progress * handY;
            world.vertex(point.x - cam.x - offsetX, point.y - cam.y - offsetY, point.z - cam.z - offsetZ,
                    RenderUtil.applyAlpha(rgb, alpha * (float) Math.min(1, i)));
        }
        world.end();
    }

    private static AABB hitBox(Entity hit, Vec3 cam) {
        double x = WorldRender.lerpX(hit) - cam.x;
        double y = WorldRender.lerpY(hit) - cam.y;
        double z = WorldRender.lerpZ(hit) - cam.z;
        double halfWidth = hit.getBbWidth() / 2.0F + 0.2F;
        double height = hit.getBbHeight() + 0.1F;
        return new AABB(x - halfWidth, y, z - halfWidth, x + halfWidth, y + height, z + halfWidth);
    }
}
