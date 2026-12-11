package com.mentalfrostbyte.jello.event;

import team.sdhq.eventBus.Event;

/**
 * An event whose call site may honour {@link #cancelled}. Modules write the field directly. Cancelling does not stop
 * later listeners; the call site reads the flag after dispatch.
 */
public class CancellableEvent extends Event {
    public boolean cancelled;

    public boolean isCancelled() {
        return this.cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}
