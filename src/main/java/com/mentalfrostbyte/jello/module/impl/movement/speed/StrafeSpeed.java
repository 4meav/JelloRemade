package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New "Strafe" mode (Meteor parity, 07 §B.3; own implementation). Sprint-jumps with full air control: the horizontal
 * speed always points along the current input, and in the air it decays the way vanilla air friction does
 * (x * 0.91 + 0.026 settles at the sprint speed), never below the base speed times "Speed". At Speed 1 this is about
 * vanilla bunny-hop distance with instant turning.
 */
@InDevelopment
public class StrafeSpeed extends Module {
    /** A sprint jump adds 0.2 to the 0.2873 sprint speed: about 1.7 times. */
    private static final double JUMP_BOOST = 1.7;

    private double speed;

    public StrafeSpeed() {
        super(ModuleCategory.MOVEMENT, "Strafe", "Sprint jumping with full air control");
        this.registerSetting(new NumberSetting<>("Speed", "Speed multiplier", 1.0F, 0.5F, 3.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Auto jump", "Jumps while moving", true));
    }

    @Override
    public void onEnable() {
        this.speed = MovementUtil.getSmartSpeed();
    }

    @EventTarget
    public void onMove(EventMove event) {
        double base = MovementUtil.getSmartSpeed() * this.getNumberValueBySettingName("Speed");
        if (!MovementUtil.isMoving() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()) {
            this.speed = base;
            return;
        }

        if (mc.player.onGround()) {
            if (this.getBooleanValueFromSettingName("Auto jump")) {
                mc.player.jumpFromGround();
                event.setY(mc.player.getDeltaMovement().y);
                this.speed = base * JUMP_BOOST;
            } else {
                this.speed = base;
            }
        } else {
            this.speed = Math.max(base, this.speed * 0.91 + 0.026);
        }

        MoveEvents.setMotion(event, this.speed);
    }
}
