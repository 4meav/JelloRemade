package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code speed/VanillaSpeed}. Upstream pressed jump and never let go, so jump stayed held after
 * disabling; here AutoJump hands the key back to the keyboard on disable.
 */
@InDevelopment
public class VanillaSpeed extends Module {
    public VanillaSpeed() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla speed");
        this.registerSetting(new BooleanSetting("AutoJump", "AutoJumps", false));
        this.registerSetting(new NumberSetting<>("Speed", "Speed value", 4.0F, 1.0F, 10.0F, 0.1F));
    }

    @Override
    public void onDisable() {
        MovementKeys.release(mc.options.keyJump);
    }

    @EventTarget
    public void onMove(EventMove event) {
        MoveEvents.setMotion(event, MovementUtil.getSmartSpeed() * this.getNumberValueBySettingName("Speed"));
        if (this.getBooleanValueFromSettingName("AutoJump")) {
            MovementKeys.setDown(mc.options.keyJump, true);
        }
    }
}
