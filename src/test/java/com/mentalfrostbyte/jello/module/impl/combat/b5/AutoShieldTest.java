package com.mentalfrostbyte.jello.module.impl.combat.b5;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoShieldTest {
    private static final AABB PLAYER = new AABB(-0.3, 64.0, -0.3, 0.3, 65.8, 0.3);

    @Test
    void anArrowFlyingStraightAtYouHits() {
        assertTrue(AutoShield.willHit(new Vec3(0.0, 65.2, -20.0), new Vec3(0.0, 0.2, 2.5), PLAYER));
    }

    @Test
    void anArrowFlyingPastYouMisses() {
        assertFalse(AutoShield.willHit(new Vec3(4.0, 65.2, -20.0), new Vec3(0.0, 0.2, 2.5), PLAYER));
    }

    @Test
    void anArrowFlyingAwayMisses() {
        assertFalse(AutoShield.willHit(new Vec3(0.0, 65.2, -5.0), new Vec3(0.0, 0.2, -2.5), PLAYER));
    }

    @Test
    void aSlowArrowThatFallsShortMisses() {
        assertFalse(AutoShield.willHit(new Vec3(0.0, 65.0, -30.0), new Vec3(0.0, 0.0, 0.4), PLAYER));
    }
}
