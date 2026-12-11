package com.mentalfrostbyte.jello.module.impl.movement.util;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The {@code EventMove}/{@code EventMoveInput} overloads that {@code MovementUtil} announces but contracts-v1 does not
 * have yet (CR-M2-7). Same behaviour as upstream's {@code MovementUtil.setMotion(EventMove, double)} and
 * {@code silentStrafe}. Delete once lane D adds them to the facade, and switch the callers back.
 */
public final class MoveEvents {
    private MoveEvents() {
    }

    /**
     * Sets the horizontal move to {@code speed} along the current input (diagonals folded into the yaw), and the
     * player's horizontal motion to match. No input sets both to zero.
     */
    public static void setMotion(EventMove event, double speed) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec2 input = player.input.getMoveVector();
        float forward = input.y;
        float strafe = input.x;
        float yaw = player.getYRot() + 90.0F;
        if (forward != 0.0F) {
            if (strafe > 0.0F) {
                yaw += forward > 0.0F ? -45.0F : 45.0F;
            } else if (strafe < 0.0F) {
                yaw += forward > 0.0F ? 45.0F : -45.0F;
            }

            strafe = 0.0F;
            forward = forward > 0.0F ? 1.0F : -1.0F;
        } else if (strafe != 0.0F) {
            strafe = strafe > 0.0F ? 1.0F : -1.0F;
        }

        double cos = Math.cos(Math.toRadians(yaw));
        double sin = Math.sin(Math.toRadians(yaw));
        event.setX((forward * cos + strafe * sin) * speed);
        event.setZ((forward * sin - strafe * cos) * speed);
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(event.getX(), motion.y, event.getZ());
    }

    /**
     * Rewrites the input so that, walking along {@code yaw} (the silent server yaw), the player still moves where the
     * keys point relative to the camera: picks the 8-way input whose direction is closest.
     */
    public static void silentStrafe(EventMoveInput event, float yaw) {
        float forward = event.forward;
        float strafe = event.strafe;
        if (forward == 0.0F && strafe == 0.0F) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        double wanted = Mth.wrapDegrees(Math.toDegrees(MovementUtil.direction(player.getYRot(), forward, strafe)));
        float bestForward = 0.0F;
        float bestStrafe = 0.0F;
        double bestDifference = Double.MAX_VALUE;
        for (float f = -1.0F; f <= 1.0F; f += 1.0F) {
            for (float s = -1.0F; s <= 1.0F; s += 1.0F) {
                if (f == 0.0F && s == 0.0F) {
                    continue;
                }

                double difference = Math.abs(wanted - Mth.wrapDegrees(Math.toDegrees(MovementUtil.direction(yaw, f, s))));
                if (difference < bestDifference) {
                    bestDifference = difference;
                    bestForward = f;
                    bestStrafe = s;
                }
            }
        }

        event.forward = bestForward;
        event.strafe = bestStrafe;
    }
}
