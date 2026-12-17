package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jumps again in mid-air: each new press of the jump key while airborne gives a normal jump (jump boost included).
 * "Max jumps" limits the air jumps until the next landing; 0 means no limit.
 */
public class AirJump extends Module {
    private boolean jumpWasDown;
    private int airJumps;

    public AirJump() {
        super(ModuleCategory.MOVEMENT, "AirJump", "Jump in mid-air");
        this.registerSetting(new NumberSetting<>("Max jumps", "Air jumps before landing, 0 for no limit", 0.0F, 0.0F, 10.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        this.jumpWasDown = true;
        this.airJumps = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        boolean jumpDown = mc.gui.screen() == null && MovementKeys.isPhysicallyDown(mc.options.keyJump);
        boolean pressed = jumpDown && !this.jumpWasDown;
        this.jumpWasDown = jumpDown;

        if (mc.player.onGround()) {
            this.airJumps = 0;
            return;
        }

        if (!pressed || mc.player.isInLiquid() || mc.player.onClimbable() || mc.player.isFallFlying() || mc.player.isPassenger()
                || mc.player.getAbilities().flying) {
            return;
        }

        int max = (int) this.getNumberValueBySettingName("Max jumps");
        if (max > 0 && this.airJumps >= max) {
            return;
        }

        this.airJumps++;
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, MovementUtil.getJumpValue(), motion.z);
    }
}
