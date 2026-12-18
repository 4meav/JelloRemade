package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** AntiKB scaling, including 26.4's explosion knockback packet (ClientboundAddEntityMotionPacket). */
class KnockbackTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void explosionImpulseScalesPerAxis() {
        ClientboundAddEntityMotionPacket packet = new ClientboundAddEntityMotionPacket(42, new Vec3(1.0, 2.0, -4.0));
        ClientboundAddEntityMotionPacket scaled = Knockback.scale(packet, 0.5, 0.25);
        assertEquals(42, scaled.id());
        assertEquals(new Vec3(0.5, 0.5, -2.0), scaled.impulse());
    }

    @Test
    void zeroRemovesTheImpulse() {
        ClientboundAddEntityMotionPacket scaled = Knockback.scale(new ClientboundAddEntityMotionPacket(7, new Vec3(3.0, 1.0, 3.0)), 0.0, 0.0);
        assertEquals(Vec3.ZERO, scaled.impulse());
    }

    @Test
    void velocityPacketScalesTheSameWay() {
        ClientboundSetEntityMotionPacket scaled = Knockback.scale(new ClientboundSetEntityMotionPacket(3, new Vec3(2.0, 4.0, 2.0)), 0.5, 0.5);
        assertEquals(3, scaled.id());
        assertEquals(new Vec3(1.0, 2.0, 1.0), scaled.movement());
    }
}
