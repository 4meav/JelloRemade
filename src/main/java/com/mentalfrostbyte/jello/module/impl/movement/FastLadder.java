package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/FastLadder}. Holding jump climbs, except on 1.8 servers through ViaFabricPlus
 * (upstream's ViaVersion check): there only touching the wall climbs, since the 1.8 ladder box is thinner.
 */
public class FastLadder extends Module {
    public FastLadder() {
        super(ModuleCategory.MOVEMENT, "FastLadder", "Allows you to climp ladders faster");
        this.registerSetting(new NumberSetting<Float>("Motion", "Climbing motion", 0.35F, 0.2F, 1.0F, 0.05F));
        this.registerSetting(new ModeSetting("Down mode", "The way you will go down on ladders", 0, "None", "OnSneak", "Always"));
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (!mc.player.onClimbable()) {
            return;
        }

        float motion = this.getNumberValueBySettingName("Motion");
        boolean jumpClimbs = MovementVersions.climbsLadderOnJump(ViaCompat.targetVersion());
        if (mc.player.horizontalCollision || jumpClimbs && ((LivingEntityAccessor) mc.player).sigma$isJumping()) {
            event.setY(motion);
            return;
        }

        String down = this.getStringSettingValueByName("Down mode");
        if ("Always".equals(down) || "OnSneak".equals(down) && mc.options.keyShift.isDown()) {
            event.setY(-motion);
        }
    }
}
