package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderFire;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.phase.*;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/Phase}: modes in upstream order, all ported. NoClip and Miniblox stay
 * {@code @InDevelopment} (a 26.x server sends their moves back; see {@link NoClipPhase}), so they cannot be turned on.
 * While on, the fire overlay is hidden (EventRenderFire, once fired: CR-M2-9).
 */
public class Phase extends ModuleWithModuleSettings {
    public Phase() {
        super(ModuleCategory.MOVEMENT, "Phase", "Allows you to go through blocks", new FullBlockPhase(), new NCPPhase(), new NoClipPhase(),
                new UnfullPhase(), new VClipPhase(), new VanillaPhase(), new MinibloxPhase());
    }

    @EventTarget
    public void onRenderFire(EventRenderFire event) {
        event.setFireHeight(0.0F);
        event.cancelled = true;
    }
}
