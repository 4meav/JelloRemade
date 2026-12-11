package com.mentalfrostbyte.jello.module.impl.movement.util;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;

import java.util.ArrayList;
import java.util.List;

/**
 * Lane M2's rules for older servers reached through ViaFabricPlus ({@code docs/VIA_ADAPTATIONS.md}, M2 section). Pure
 * functions of the target version so they can be unit-tested; modules pass {@code ViaCompat.targetVersion()}, which is
 * native without ViaFabricPlus and in singleplayer. Auto-detect compares like native.
 */
public final class MovementVersions {
    private MovementVersions() {
    }

    /** Elytra exist from 1.9 (ElytraFly). */
    public static boolean hasElytra(TargetVersion target) {
        return target.newerThanOrEqualTo(TargetVersion.V1_9);
    }

    /**
     * From 1.9 the client moves its vehicle and reports it ({@code ServerboundMoveVehiclePacket}). A 1.8 server moves
     * boats itself (ViaFabricPlus emulates 1.8 boats), so BoatFly has nothing to drive there.
     */
    public static boolean clientDrivesBoats(TargetVersion target) {
        return target.newerThanOrEqualTo(TargetVersion.V1_9);
    }

    /** Upstream FastLadder: on 1.8 (thinner ladder box) jumping climbs only while touching the wall. */
    public static boolean climbsLadderOnJump(TargetVersion target) {
        return target.newerThanOrEqualTo(TargetVersion.V1_9);
    }

    /** Upstream VanillaPhase: how far into the wall the reported position goes. */
    public static double phaseInset(TargetVersion target) {
        return target.olderThanOrEqualTo(TargetVersion.V1_8) ? 0.0625 : 1.0E-6;
    }

    /**
     * Upstream VanillaFly's kick bypass. A 1.8 server resets its floating counter only near blocks, so the 1.8 branch
     * touches the ground by packet. From 1.9 any tick that falls more than 0.03125 resets it.
     */
    public static boolean kickBypassTouchesGround(TargetVersion target) {
        return target.olderThanOrEqualTo(TargetVersion.V1_8);
    }

    /**
     * The heights {@link #kickBypassTouchesGround} sends, from {@code y} with the ground at {@code ground}: down in
     * steps of 9 (a 1.8 server refuses moves of 10 blocks or more), the ground, back up the same steps, then {@code y}.
     */
    public static List<Double> kickBypassGroundPath(double y, double ground) {
        List<Double> down = new ArrayList<>();
        for (double stepY = y; stepY > ground + 9.0; ) {
            stepY -= 9.0;
            down.add(stepY);
        }
        List<Double> path = new ArrayList<>(down);
        path.add(ground);
        for (int i = down.size() - 1; i >= 0; i--) {
            path.add(down.get(i));
        }
        path.add(y);
        return path;
    }

    /**
     * Sprint "Omni" on 1.21.4 and older: ViaFabricPlus replaces {@code canStartSprinting} there (cancellable HEAD, and a
     * redirect of its call in {@code aiStep}) with the old rule, which wants a forward input of at least 0.8 through its
     * own {@code isWalking1_21_4} and never reads {@code hasForwardImpulse} alone, so {@code ClientInputMixin}'s omni hook
     * cannot start a sideways or backwards sprint. Whether the omni hook in {@code LocalPlayerOmniSprintMixin} starts it:
     * omni on, not sprinting, sprint key held, moving but not forward enough for ViaFabricPlus' own start, and the
     * other start conditions met ({@code canSprintOtherwise}). Keeping the sprint needs nothing: from 1.14.2
     * ViaFabricPlus' stop check reads {@code hasForwardImpulse}; up to 1.14.1 it stops each tick and this restarts it
     * before the movement.
     */
    public static boolean omniStartsSprint(TargetVersion target, boolean omni, boolean sprinting, boolean sprintKey,
                                           float strafe, float forward, boolean canSprintOtherwise) {
        return omni && !sprinting && sprintKey && canSprintOtherwise && target.olderThanOrEqualTo(TargetVersion.V1_21_4)
                && strafe * strafe + forward * forward > 1.0E-5F && forward < 0.8F;
    }

    /**
     * Servers up to 26.2 expect a swing packet with a placement; 26.3 swings from the use packet. For "NoSwing" on those
     * servers, a punch packet goes out instead of the animation: Via turns it into the swing (VIA_ADAPTATIONS, A3).
     */
    public static boolean placementNeedsSwingPacket(TargetVersion target) {
        return target.olderThanOrEqualTo(TargetVersion.V26_2);
    }
}
