package com.mentalfrostbyte.jello.hooks;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import net.minecraft.world.phys.Vec3;

/**
 * The version checks of lane A's ViaFabricPlus adaptations (docs/VIA_ADAPTATIONS.md, rows A1, A2, A5, A7). The mixins
 * pass {@code ViaCompat.targetVersion()}; native (and auto-detect, singleplayer, no ViaFabricPlus) never matches, so
 * the native path stays as it was. Each range is the one of the ViaFabricPlus 5.1.4 mixin the row works around.
 * <p>
 * Not behaviour-tested on an old server: the decisions are unit-tested with fake versions only.
 */
public final class ViaGates {
    private ViaGates() {
    }

    /**
     * A1: on 1.21.9 and older ViaFabricPlus redirects the {@code canStartSprinting()} and {@code shouldStopRunSprinting()}
     * calls in {@code LocalPlayer.aiStep} (and returns early from both methods), so Sigma's return-value hooks may not
     * run. A cancelled {@code EventSprint} then stops the sprint before the movement, as the stop check would have;
     * like vanilla's run-sprint check, swimming is left alone.
     */
    public static boolean viaOverridesSprintChecks(TargetVersion version) {
        return version.olderThanOrEqualTo(TargetVersion.V1_21_9);
    }

    public static boolean forceSprintOff(TargetVersion version, boolean sprintBlocked, boolean sprinting, boolean swimming) {
        return sprintBlocked && sprinting && !swimming && viaOverridesSprintChecks(version);
    }

    /**
     * A2: on 1.20.5 and older ViaFabricPlus replaces {@code Entity.collide} from a cancellable HEAD (the old step
     * rules), so the native {@code EventStep} site never runs.
     */
    public static boolean viaReplacesCollide(TargetVersion version) {
        return version.olderThanOrEqualTo(TargetVersion.V1_20_5);
    }

    /**
     * A2: whether {@code collide} returned a step: something else than the plain collision, with a rise. The native
     * site fires under the same rule (a step vector with {@code y != 0}).
     */
    public static boolean isStep(Vec3 result, Vec3 plainCollision) {
        return result.y != 0.0 && !result.equals(plainCollision);
    }

    /**
     * A5: on 1.8 and older ViaFabricPlus redirects the {@code lastOnGround} read in {@code sendPosition} so the status
     * packet goes out every tick (1.8's idle packet). Its range also skips 1.3.1 to 1.4.1, which this check includes;
     * {@code TargetVersion} has no constants for them.
     */
    public static boolean viaSendsIdlePacket(TargetVersion version) {
        return version.olderThanOrEqualTo(TargetVersion.V1_8);
    }

    /** A7: 1.21.4 and older keep a diagonal input at sqrt(2) (ViaFabricPlus's input tick does too). */
    public static boolean normalizesDiagonal(TargetVersion version) {
        return version.newerThan(TargetVersion.V1_21_4);
    }

    /**
     * A7: on 1.21 and older ViaFabricPlus redirects the jump's {@code Math.max(jumpPower, y)} to {@code jumpPower}, which
     * drops {@code EventJump}'s y. When a listener changed y, it takes part again, as natively; an unchanged y keeps
     * ViaFabricPlus's value, so its emulation of the old jump stays.
     *
     * @param value    the jump's y as computed (ViaFabricPlus's value on old versions)
     * @param eventY   {@code EventJump}'s y after the listeners
     * @param initialY the y the event started from
     */
    public static double jumpY(TargetVersion version, double value, double eventY, double initialY) {
        return eventY != initialY && version.olderThanOrEqualTo(TargetVersion.V1_21) ? Math.max(value, eventY) : value;
    }
}
