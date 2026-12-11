package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code speed/SlowHopSpeed}. Upstream jumped on every grounded tick whatever "AutoJump" said, even
 * standing still; here the setting gates the jump (on by default) and it only hops while moving.
 */
@InDevelopment
public class SlowHopSpeed extends Module {
    private int airTicks;
    private double speed;

    public SlowHopSpeed() {
        super(ModuleCategory.MOVEMENT, "SlowHop", "SlowHop speed");
        this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
    }

    @Override
    public void onEnable() {
        this.speed = MovementUtil.getSmartSpeed();
        this.airTicks = 2;
    }

    @Override
    public void onDisable() {
        MovementUtil.moveInDirection(MovementUtil.getSmartSpeed());
    }

    @EventTarget
    public void onMove(EventMove event) {
        double base = MovementUtil.getSmartSpeed();
        if (!mc.player.onGround()) {
            this.airTicks++;
            this.speed = Math.max(base, 0.36 - this.airTicks / 250.0);
            MoveEvents.setMotion(event, this.speed);
        } else {
            this.airTicks = 0;
            if (this.getBooleanValueFromSettingName("AutoJump") && MovementUtil.isMoving()) {
                mc.player.jumpFromGround();
                event.setY(mc.player.getDeltaMovement().y);
            }
        }
    }

    /** EventJump fires for every living entity and carries none (CR-M2-6); in practice only the local player jumps. */
    @EventTarget
    public void onJump(EventJump event) {
        event.setY(0.407 + 0.1 * MovementUtil.getJumpBoost());
        this.airTicks = 0;
        event.setStrafeSpeed(1.8);
    }
}
