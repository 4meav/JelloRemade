package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderFire;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.phase.*;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/Phase}: modes in upstream order; NoClip, FullBlock, VClip and Vanilla are ported,
 * NCP, Unfull and Miniblox (P2) stay F3's stubs. While on, the in-wall and fire overlays are hidden.
 */
@InDevelopment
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
