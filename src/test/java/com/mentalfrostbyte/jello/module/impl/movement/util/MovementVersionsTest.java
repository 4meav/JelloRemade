package com.mentalfrostbyte.jello.module.impl.movement.util;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** M2's old-server branches across the versions they switch on, and native. */
class MovementVersionsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void elytraAndBoatsFromOneNine() {
        for (TargetVersion old : new TargetVersion[]{TargetVersion.V1_7_6, TargetVersion.V1_8}) {
            assertFalse(MovementVersions.hasElytra(old), old.name());
            assertFalse(MovementVersions.clientDrivesBoats(old), old.name());
            assertFalse(MovementVersions.climbsLadderOnJump(old), old.name());
        }
        for (TargetVersion newer : new TargetVersion[]{TargetVersion.V1_9, TargetVersion.V1_12_2, TargetVersion.V26_2,
                TargetVersion.NATIVE}) {
            assertTrue(MovementVersions.hasElytra(newer), newer.name());
            assertTrue(MovementVersions.clientDrivesBoats(newer), newer.name());
            assertTrue(MovementVersions.climbsLadderOnJump(newer), newer.name());
        }
    }

    @Test
    void oneEightPhaseAndKickBypass() {
        assertEquals(0.0625, MovementVersions.phaseInset(TargetVersion.V1_8));
        assertEquals(0.0625, MovementVersions.phaseInset(TargetVersion.V1_7_6));
        assertEquals(1.0E-6, MovementVersions.phaseInset(TargetVersion.V1_9));
        assertEquals(1.0E-6, MovementVersions.phaseInset(TargetVersion.NATIVE));

        assertTrue(MovementVersions.kickBypassTouchesGround(TargetVersion.V1_8));
        assertFalse(MovementVersions.kickBypassTouchesGround(TargetVersion.V1_9));
        assertFalse(MovementVersions.kickBypassTouchesGround(TargetVersion.NATIVE));
    }

    @Test
    void swingPacketUpToTwentySixTwo() {
        assertTrue(MovementVersions.placementNeedsSwingPacket(TargetVersion.V1_8));
        assertTrue(MovementVersions.placementNeedsSwingPacket(TargetVersion.V1_21_4));
        assertTrue(MovementVersions.placementNeedsSwingPacket(TargetVersion.V26_2));
        assertFalse(MovementVersions.placementNeedsSwingPacket(TargetVersion.NATIVE));
    }
}
