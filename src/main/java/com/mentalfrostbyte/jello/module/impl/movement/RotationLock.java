package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.util.Mth;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Holds the camera's yaw for highway travel. "Snap 45" and "Snap 90" lock to the nearest diagonal or axis when the
 * module is turned on; "Custom" holds "Yaw" (and follows it when the setting changes). "Lock pitch" holds "Pitch"
 * as well. The mouse cannot turn the locked axes while it is on.
 */
public class RotationLock extends Module {
    private final ModeSetting mode;
    private float snappedYaw;

    public RotationLock() {
        super(ModuleCategory.MOVEMENT, "RotationLock", "Holds your yaw for highway travel");
        this.registerSetting(this.mode = new ModeSetting("Mode", "Which yaw to hold", 0, "Snap 45", "Snap 90", "Custom"));
        this.registerSetting(new NumberSetting<>("Yaw", "Custom: yaw to hold", 0.0F, -180.0F, 180.0F, 1.0F)
                .setHidden(() -> !"Custom".equals(this.mode.getCurrentValue())));
        this.registerSetting(new BooleanSetting("Lock pitch", "Hold the pitch too", false));
        this.registerSetting(new NumberSetting<>("Pitch", "Pitch to hold", 0.0F, -90.0F, 90.0F, 1.0F)
                .setHidden(() -> !this.getBooleanValueFromSettingName("Lock pitch")));
    }

    @Override
    public void onEnable() {
        if (mc.player != null) {
            this.snap();
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        float yaw = "Custom".equals(this.mode.getCurrentValue()) ? this.getNumberValueBySettingName("Yaw") : this.snappedYaw;
        // Keep the yaw's turn count so the camera does not spin back to -180..180.
        float current = mc.player.getYRot();
        float target = current + Mth.wrapDegrees(yaw - current);
        mc.player.setYRot(target);
        mc.player.yRotO = target;
        mc.player.setYHeadRot(target);

        if (this.getBooleanValueFromSettingName("Lock pitch")) {
            float pitch = this.getNumberValueBySettingName("Pitch");
            mc.player.setXRot(pitch);
            mc.player.xRotO = pitch;
        }
    }

    private void snap() {
        float step = "Snap 90".equals(this.mode.getCurrentValue()) ? 90.0F : 45.0F;
        this.snappedYaw = Math.round(Mth.wrapDegrees(mc.player.getYRot()) / step) * step;
    }
}
