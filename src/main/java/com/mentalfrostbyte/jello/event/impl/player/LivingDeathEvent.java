package com.mentalfrostbyte.jello.event.impl.player;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import team.sdhq.eventBus.Event;

/**
 * A living entity died from a living attacker.
 */
public class LivingDeathEvent extends Event {
    private final LivingEntity entity;
    private final DamageSource source;

    public LivingDeathEvent(LivingEntity entity, DamageSource source) {
        this.entity = entity;
        this.source = source;
    }

    public LivingEntity getEntity() {
        return this.entity;
    }

    public DamageSource getSource() {
        return this.source;
    }
}
