package com.mentalfrostbyte.jello.module.impl.movement.highjump;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/** Port of upstream {@code highjump/VanillaHighJump}. The HighJump container is unchanged from F3's stub (4 modes). */
@InDevelopment
public class VanillaHighJump extends Module {
    public VanillaHighJump() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Highjump for minecraft vanilla");
        this.registerSetting(new NumberSetting<>("Motion", "Highjump motion", 0.75F, 0.42F, 5.0F, 0.05F));
    }

    /** EventJump carries no entity (CR-M2-6); on the client only the local player jumps in practice. */
    @EventTarget
    public void onJump(EventJump event) {
        event.setY(this.getNumberValueBySettingName("Motion"));
    }
}
