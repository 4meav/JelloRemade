package com.mentalfrostbyte.jello.module.impl.combat.killaura;

import net.minecraft.world.entity.Entity;

/**
 * A KillAura target, optionally with an expiry (Switch mode). Two instances are equal when they wrap the same entity.
 */
public class TimedEntity {
    private final Entity entity;
    private final ExpirationTimer expirationTimer;

    public TimedEntity(Entity entity) {
        this(entity, null);
    }

    public TimedEntity(Entity entity, ExpirationTimer timer) {
        this.entity = entity;
        this.expirationTimer = timer;
    }

    public Entity getEntity() {
        return this.entity;
    }

    public boolean isExpired() {
        return this.expirationTimer != null && this.expirationTimer.hasExpired();
    }

    public ExpirationTimer getTimer() {
        return this.expirationTimer;
    }

    @Override
    public boolean equals(Object obj) {
        return obj == this || obj instanceof TimedEntity other && other.getEntity() == this.getEntity();
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this.entity);
    }
}
