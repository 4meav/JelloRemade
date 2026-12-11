package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code speed/LegitSpeed}: sprint-jumping by holding the keys. Upstream kept jump held after the
 * player stopped moving (hopping in place); here the keys go back to the keyboard when not moving.
 */
@InDevelopment
public class LegitSpeed extends Module {
    public LegitSpeed() {
        super(ModuleCategory.MOVEMENT, "Legit", "Legit Sprint jumping.");
        this.registerSetting(new BooleanSetting("Sprint", "Sprints when walking", true));
        this.registerSetting(new BooleanSetting("AutoJump", "Automatically jumps for you.", true));
    }

    @Override
    public void onDisable() {
        MovementKeys.release(mc.options.keySprint);
        MovementKeys.release(mc.options.keyJump);
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre()) {
            return;
        }

        boolean moving = MovementUtil.isMoving();
        if (this.getBooleanValueFromSettingName("Sprint")) {
            MovementKeys.setDown(mc.options.keySprint, moving || MovementKeys.isPhysicallyDown(mc.options.keySprint));
        }

        if (this.getBooleanValueFromSettingName("AutoJump")) {
            MovementKeys.setDown(mc.options.keyJump, moving || MovementKeys.isPhysicallyDown(mc.options.keyJump));
        }
    }
}
