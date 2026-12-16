package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Jello and Jello Legit): keeps the sprint key held, so you sprint whenever vanilla would let you sprint with the key held
 * (moving forward, enough food, not using an item). It is {@link AutoSprint} without Omni, Keep Sprint and NoJumpDelay,
 * which servers like Hypixel do not allow.
 */
public class ToggleSprint extends Module {
    public ToggleSprint() {
        super(ModuleCategory.PLAYER, "ToggleSprint", "Always sprints when you walk forward");
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player != null) {
            MovementKeys.setDown(mc.options.keySprint, true);
        }
    }

    @Override
    public void onDisable() {
        MovementKeys.release(mc.options.keySprint);
    }
}
