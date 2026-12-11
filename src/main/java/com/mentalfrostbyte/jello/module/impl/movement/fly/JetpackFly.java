package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import team.sdhq.eventBus.annotations.EventTarget;

/** Port of upstream {@code fly/JetpackFly}: jumps every tick while the jump key is held, even mid-air. */
@InDevelopment
public class JetpackFly extends Module {
    public JetpackFly() {
        super(ModuleCategory.MOVEMENT, "Jetpack", "A jetpack type fly");
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player != null && ((LivingEntityAccessor) mc.player).sigma$isJumping()) {
            mc.player.jumpFromGround();
        }
    }
}
