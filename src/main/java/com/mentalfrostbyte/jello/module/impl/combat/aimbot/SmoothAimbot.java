package com.mentalfrostbyte.jello.module.impl.combat.aimbot;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.Aimbot;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Eases the camera towards a randomized point on the target, faster when the target moves. Idle while looking
 * steeply down (pitch over 45).
 * <p>
 * Changes from upstream: the per-frame step is scaled by 60 / FPS, so the turn speed matches upstream at 60 FPS
 * and no longer grows with the frame rate (upstream multiplied by the FPS, so it was FPS-squared fast); a step
 * never passes the aim point, which stops the jitter around it.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class SmoothAimbot extends Module {
    private Entity lastPointed;
    private double aimHeightOffset;

    public SmoothAimbot() {
        super(ModuleCategory.COMBAT, "Smooth", "Automatically aims at players");
        this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        LocalPlayer player = mc.player;
        if (player == null || player.getXRot() > 45.0F) {
            return;
        }
        Entity target = ((Aimbot) this.access()).getTarget(this.getNumberValueBySettingName("Range"));
        if (target == null) {
            return;
        }

        float[] aim = this.toEntity(target);
        double pitchDiff = Math.abs(player.getXRot() - aim[1]);
        double yawDiff = Math.abs(player.getYRot() - aim[0]);
        double targetSpeed = Math.abs((target.getX() - target.xo) * 2.14 + (target.getZ() - target.zo) * 2.14);
        double frameScale = 60.0 / Math.max(1, mc.getFps());
        double gain = 0.05 * 60.0 * (targetSpeed + 1.0);

        double pitchStep = Math.min(pitchDiff, (gain * pitchDiff / 90.0 + Math.min(0.5, yawDiff)) * frameScale);
        double yawStep = Math.min(yawDiff, (gain * yawDiff / 90.0 + Math.min(0.5, pitchDiff)) * frameScale);

        player.setXRot((float) (player.getXRot() + Math.signum(aim[1] - player.getXRot()) * pitchStep));
        player.setYRot((float) (player.getYRot() + Math.signum(aim[0] - player.getYRot()) * yawStep));
        player.setYHeadRot(player.getYRot());
    }

    /** Yaw and pitch (unwrapped, relative to the current view) to a point near the target's head. */
    private float[] toEntity(Entity target) {
        LocalPlayer player = mc.player;
        if (mc.crosshairPickEntity == null && this.lastPointed != null) {
            this.aimHeightOffset = Math.random();
        }
        this.lastPointed = mc.crosshairPickEntity;

        double headYaw = (target.getYHeadRot() + 90.0F) * Math.PI / 180.0;
        double dx = target.getX() - player.getX() + Math.cos(headYaw) * 0.14;
        double dy = target.getY() - 1.6 - this.aimHeightOffset + target.getEyeHeight() - player.getY();
        double dz = target.getZ() - player.getZ() + Math.sin(headYaw) * 0.14;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = player.getYRot() + Mth.wrapDegrees((float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F - player.getYRot());
        float pitch = player.getXRot() + Mth.wrapDegrees((float) -(Math.atan2(dy, horizontal) * 180.0 / Math.PI) - player.getXRot());
        return new float[]{yaw, pitch};
    }
}
