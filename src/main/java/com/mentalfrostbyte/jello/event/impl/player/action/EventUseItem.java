package com.mentalfrostbyte.jello.event.impl.player.action;

import team.sdhq.eventBus.Event;

/**
 * Overrides "use key held" for the stop-using decision and the auto-repeat use.
 */
public class EventUseItem extends Event {
    public boolean useItem;

    public EventUseItem(boolean useItem) {
        this.useItem = useItem;
    }
}
