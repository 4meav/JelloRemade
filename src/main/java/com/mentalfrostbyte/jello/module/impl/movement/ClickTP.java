package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.BasicClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.MinibloxClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.clicktp.SpartanClickTP;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/ClickTP}: the target marker (spinning arrows over the aimed block) and the aim
 * ray. Drawn with the GL11 compat layer inside {@link EventRender3D}, as upstream. Unlike upstream, a ray that hits
 * nothing gives no target (upstream drew at, and teleported to, the end of the ray, or crashed on a null hit).
 */
@InDevelopment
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
        GL11.glBlendFunc(770, 771);
        GL11.glEnable(3042);
        GL11.glEnable(2848);
        GL11.glDisable(3553);
        GL11.glDisable(2929);
        GL11.glDepthMask(false);
        GL11.glPushMatrix();
        GL11.glTranslated(x, y, z);
        GL11.glRotatef((float) (mc.player.tickCount % 90 * 4), 0.0F, 1.0F, 0.0F);
        this.drawArrows();
        GL11.glPopMatrix();
        GL11.glEnable(3553);
        GL11.glEnable(2929);
        GL11.glDisable(2848);
        GL11.glDepthMask(true);
        GL11.glDisable(3042);
    }

    /** Four arrows pointing in, and four mirrored below. */
    private void drawArrows() {
        for (int angle = 0; angle <= 270; angle += 90) {
            GL11.glPushMatrix();
            GL11.glRotatef(angle, 0.0F, 1.0F, 0.0F);
            this.drawArrow(77.0F, 177 + angle / 10, 206 + angle / 10);
            GL11.glPopMatrix();
        }

        for (int angle = 0; angle <= 270; angle += 90) {
            GL11.glPushMatrix();
            GL11.glRotatef(angle, 0.0F, 1.0F, 0.0F);
            GL11.glRotatef(180.0F, 1.0F, 0.0F, 0.0F);
            this.drawArrow(77.0F, 177 + angle / 10, 206 + angle / 10);
            GL11.glPopMatrix();
        }
    }

    private void drawArrow(float red, float green, float blue) {
        GL11.glColor3f(red / 255.0F, green / 255.0F, blue / 255.0F);
        GL11.glTranslatef(0.0F, 0.0F, 0.3F);
        GL11.glNormal3f(0.0F, 0.0F, 1.0F);
        GL11.glRotated(-37.0, 1.0, 0.0, 0.0);
        GL11.glBegin(6);
        GL11.glVertex2f(0.0F, 0.4985F);
        GL11.glVertex2f(-0.3F, 0.0F);
        GL11.glVertex2f(0.3F, 0.0F);
        GL11.glEnd();
    }
}
