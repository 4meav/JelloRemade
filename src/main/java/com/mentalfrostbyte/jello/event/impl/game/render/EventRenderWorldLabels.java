package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;

/** Once a frame, under the HUD and with the HUD hidden too: paint the labels pinned to points in the world. */
public class EventRenderWorldLabels extends CancellableEvent {
    public final WorldLabels labels;

    public EventRenderWorldLabels(WorldLabels labels) {
        this.labels = labels;
    }
}
