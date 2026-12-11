package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/SafeWalk}: forces vanilla's sneak edge back-off while on the ground. BlockFly
 * handles edges itself, so SafeWalk stands down while it is on.
 */
@InDevelopment
public class SafeWalk extends Module {
    public SafeWalk() {
        super(ModuleCategory.MOVEMENT, "SafeWalk", "Doesn't let you run off edges");
    }

    @EventTarget
    public void onSafeWalk(EventSafeWalk event) {
        if (mc.player != null && mc.player.onGround() && !Client.getInstance().isModuleEnabled(BlockFly.class)) {
            event.setSafe(true);
        }
    }
}
