package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.BasicClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.MinibloxClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.SpartanClickTP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldShapes;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/ClickTP}: the target marker (spinning arrows over the aimed block) and the aim
 * ray. Drawn inside {@link EventRender3D} on the UI 6 world canvas. Unlike upstream, a ray that hits
 * nothing gives no target (upstream drew at, and teleported to, the end of the ray, or crashed on a null hit).
 */
public class ClickTP extends ModuleWithModuleSettings {
    private final NumberSetting<Float> maxRange;

    public ClickTP() {
        super(ModuleCategory.MOVEMENT, "ClickTP", "TP's you when you click", new BasicClickTP(), new MinibloxClickTP(), new SpartanClickTP());
        this.registerSetting(new BooleanSetting("Sneak", "Allows teleport only when sneaking", true));
        this.registerSetting(new BooleanSetting("Auto Disable", "Disable ClickTP after teleporting", true));
        this.registerSetting(this.maxRange = new NumberSetting<>("Maximum range", "Maximum range of the teleport", 100.0F, 10.0F, 300.0F, 1.0F));
    }

    /** The aimed block within "Maximum range", or null. */
    public BlockPos getRotationHit() {
        BlockHitResult hit = BlockUtil.rayTrace(mc.player.getYRot(), mc.player.getXRot(), this.maxRange.currentValue);
        return hit != null && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    /** Whether "Sneak" allows a teleport right now. */
    public boolean isArmed() {
        return mc.player.isShiftKeyDown() || !this.getBooleanValueFromSettingName("Sneak");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (!this.isArmed()) {
            return;
        }

        BlockPos pos = this.getRotationHit();
        if (pos == null) {
            return;
        }

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        this.drawMarker(pos.getX() + 0.5 - camera.x, pos.getY() + 1 - camera.y, pos.getZ() + 0.5 - camera.z);
    }

    private void drawMarker(double x, double y, double z) {
        Matrix4f at = new Matrix4f().translate((float) x, (float) y, (float) z)
                .rotateY((float) Math.toRadians(mc.player.tickCount % 90 * 4));
        try (Ui6World world = Ui6World.begin()) {
            world.start(Ui6World.Mode.TRIANGLES);
            this.drawArrows(world, at);
            world.end();
        }
    }

    /** Four arrows pointing in, and four mirrored below. */
    private void drawArrows(Ui6World world, Matrix4f at) {
        for (int angle = 0; angle <= 270; angle += 90) {
            Matrix4f arrow = new Matrix4f(at).rotateY((float) Math.toRadians(angle));
            this.drawArrow(world, arrow, 77, 177 + angle / 10, 206 + angle / 10);
        }

        for (int angle = 0; angle <= 270; angle += 90) {
            Matrix4f arrow = new Matrix4f(at).rotateY((float) Math.toRadians(angle)).rotateX((float) Math.PI);
            this.drawArrow(world, arrow, 77, 177 + angle / 10, 206 + angle / 10);
        }
    }

    private void drawArrow(Ui6World world, Matrix4f arrow, int red, int green, int blue) {
        int color = 0xFF000000 | red << 16 | green << 8 | blue;
        arrow.translate(0.0F, 0.0F, 0.3F).rotateX((float) Math.toRadians(-37.0));
        WorldShapes.triangle(world,
                arrow.transformPosition(new Vector3f(0.0F, 0.4985F, 0.0F)),
                arrow.transformPosition(new Vector3f(-0.3F, 0.0F, 0.0F)),
                arrow.transformPosition(new Vector3f(0.3F, 0.0F, 0.0F)), color, color, color);
    }
}
