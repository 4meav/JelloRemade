package com.mentalfrostbyte.jello.compat.via;

import com.mentalfrostbyte.jello.hooks.ViaGates;
import net.minecraft.SharedConstants;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lane A's ViaFabricPlus gates (VIA_ADAPTATIONS rows A1, A2, A5, A7) with fake versions. The hooks only act through
 * these decisions, so native (and auto-detect, and versions newer than the ranges) must never match.
 */
class ViaGatesTest {
    private static final TargetVersion LEGACY_1_6_4 = TargetVersion.of(TargetVersion.Era.RELEASE_INITIAL, 78, "1.6.4");
    private static final TargetVersion BETA_1_7_3 = TargetVersion.of(TargetVersion.Era.BETA_LATER, 14, "b1.7-b1.7.3");
    private static final TargetVersion FUTURE = TargetVersion.release(TargetVersion.NATIVE.protocol() + 50, "fake-future");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
    }

    private static List<TargetVersion> unaffected() {
        return List.of(TargetVersion.NATIVE, TargetVersion.autoDetect(-2, "auto-detect"), FUTURE, TargetVersion.V26_2, TargetVersion.V26_1);
    }

    @Test
    void nativeAutoDetectAndNewerVersionsLeaveEverythingAsIs() {
        for (TargetVersion version : unaffected()) {
            assertFalse(ViaGates.viaOverridesSprintChecks(version), version.name());
            assertFalse(ViaGates.forceSprintOff(version, true, true, false), version.name());
            assertFalse(ViaGates.viaReplacesCollide(version), version.name());
            assertFalse(ViaGates.viaSendsIdlePacket(version), version.name());
            assertTrue(ViaGates.normalizesDiagonal(version), version.name());
            assertEquals(0.42, ViaGates.jumpY(version, 0.42, 0.9, 0.0), version.name());
        }
    }

    @Test
    void sprintBlockIsEnforcedOn1_21_9AndOlderOnlyWhenBlockedSprintingAndNotSwimming() {
        assertTrue(ViaGates.viaOverridesSprintChecks(TargetVersion.V1_21_9));
        assertTrue(ViaGates.viaOverridesSprintChecks(TargetVersion.V1_8));
        assertTrue(ViaGates.viaOverridesSprintChecks(LEGACY_1_6_4));

        assertTrue(ViaGates.forceSprintOff(TargetVersion.V1_21_4, true, true, false));
        assertFalse(ViaGates.forceSprintOff(TargetVersion.V1_21_4, false, true, false), "not blocked");
        assertFalse(ViaGates.forceSprintOff(TargetVersion.V1_21_4, true, false, false), "not sprinting");
        assertFalse(ViaGates.forceSprintOff(TargetVersion.V1_21_4, true, true, true), "swimming is left alone");
    }

    @Test
    void stepFallbackAppliesFrom1_20_5Down() {
        assertTrue(ViaGates.viaReplacesCollide(TargetVersion.V1_20_5));
        assertTrue(ViaGates.viaReplacesCollide(TargetVersion.V1_12_2));
        assertTrue(ViaGates.viaReplacesCollide(BETA_1_7_3));
        assertFalse(ViaGates.viaReplacesCollide(TargetVersion.V1_21));
    }

    @Test
    void aStepIsAnyResultOtherThanThePlainCollisionWithARise() {
        Vec3 plain = new Vec3(0.0, 0.0, 0.1);
        assertTrue(ViaGates.isStep(new Vec3(0.2, 0.5, 0.2), plain));
        assertFalse(ViaGates.isStep(new Vec3(0.0, 0.0, 0.1), plain), "the plain collision");
        assertFalse(ViaGates.isStep(new Vec3(0.2, 0.0, 0.2), plain), "no rise");
    }

    @Test
    void idlePacketGateIs1_8AndOlder() {
        assertTrue(ViaGates.viaSendsIdlePacket(TargetVersion.V1_8));
        assertTrue(ViaGates.viaSendsIdlePacket(TargetVersion.V1_7_2));
        assertTrue(ViaGates.viaSendsIdlePacket(LEGACY_1_6_4));
        assertFalse(ViaGates.viaSendsIdlePacket(TargetVersion.V1_9));
    }

    @Test
    void diagonalIsNormalizedAbove1_21_4Only() {
        assertFalse(ViaGates.normalizesDiagonal(TargetVersion.V1_21_4));
        assertFalse(ViaGates.normalizesDiagonal(TargetVersion.V1_8));
        assertTrue(ViaGates.normalizesDiagonal(TargetVersion.V1_21_5));
    }

    @Test
    void aChangedJumpYTakesPartAgainOn1_21AndOlder() {
        // ViaFabricPlus returned jumpPower (0.42); a listener raised y to 0.9.
        assertEquals(0.9, ViaGates.jumpY(TargetVersion.V1_21, 0.42, 0.9, 0.1));
        assertEquals(0.42, ViaGates.jumpY(TargetVersion.V1_21, 0.42, 0.2, 0.1), "a lower y loses to the jump power, as natively");
        assertEquals(0.42, ViaGates.jumpY(TargetVersion.V1_21, 0.42, 0.6, 0.6), "unchanged: ViaFabricPlus's value stays");
        assertEquals(0.42, ViaGates.jumpY(TargetVersion.V1_21_2, 0.42, 0.9, 0.1), "1.21.2 and newer: no redirect");
    }
}
