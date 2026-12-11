package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.world.entity.Entity;

/**
 * Cancel hides the vanilla name tag.
 */
public class EventRenderNameTag extends CancellableEvent {
    private final Entity entity;

    public EventRenderNameTag(Entity entity) {
        this.entity = entity;
    }

    public Entity getEntity() {
        return this.entity;
    }
}
