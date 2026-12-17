package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Swims at a set speed: the movement keys move along the camera's yaw at "Speed", jump rises and sneak sinks at
 * "Vertical speed". With no key held the vanilla water drag applies. "Lava" does the same in lava.
 */
public class FastSwim extends Module {
    public FastSwim() {
        super(ModuleCategory.MOVEMENT, "FastSwim", "Swim faster in water and lava");
        this.registerSetting(new NumberSetting<>("Speed", "Horizontal swim speed", 0.3F, 0.1F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<>("Vertical speed", "Rise and sink speed", 0.15F, 0.05F, 0.6F, 0.01F));
        this.registerSetting(new BooleanSetting("Lava", "Also in lava", true));
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null || mc.player.isPassenger() || mc.player.getAbilities().flying) {
            return;
        }

        boolean swimming = mc.player.isInWater() || this.getBooleanValueFromSettingName("Lava") && mc.player.isInLava();
        if (!swimming) {
            return;
        }

        if (MovementUtil.isMoving()) {
            MovementUtil.setMotion(event, this.getNumberValueBySettingName("Speed"));
        }

        boolean up = mc.options.keyJump.isDown();
        boolean down = mc.options.keyShift.isDown();
        if (up != down) {
            double vertical = this.getNumberValueBySettingName("Vertical speed");
            double y = up ? vertical : -vertical;
            event.setY(y);
            Vec3 motion = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(motion.x, y, motion.z);
        }
    }
}
