package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.HotbarUse;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Wind charge jump: each jump from the ground throws a wind charge from the offhand or hotbar at your feet (without
 * visibly switching slots), so its burst launches you higher. "Pitch" aims the throw; 90 is straight down, lower
 * values push you forward as well. Skipped while the charge is cooling down.
 */
public class AutoWindCharge extends Module {
    public AutoWindCharge() {
        super(ModuleCategory.MOVEMENT, "AutoWindCharge", "Throws a wind charge down when you jump");
        this.registerSetting(new NumberSetting<>("Pitch", "Throw angle, 90 is straight down", 90.0F, 45.0F, 90.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Only moving", "Only when a movement key is held", false));
    }

    @EventTarget
    public void onJump(EventJump event) {
        if (mc.player == null || mc.player.isInLiquid() || mc.player.isPassenger() || !mc.player.onGround()) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Only moving") && !MovementUtil.isMoving()) {
            return;
        }

        HotbarUse.use(Items.WIND_CHARGE, this.getNumberValueBySettingName("Pitch"));
    }
}
