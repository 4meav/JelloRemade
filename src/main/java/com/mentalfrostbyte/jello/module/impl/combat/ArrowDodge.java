package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Steps out of the way of arrows (and tridents) flying at you: follows each one's path for "Lookahead" ticks and,
 * if it would hit you, walks sideways away from that path. Only your normal walking input is changed.
 */
public class ArrowDodge extends Module {
    private static final double GRAVITY = 0.05;
    private static final double DRAG = 0.99;

    public ArrowDodge() {
        super(ModuleCategory.COMBAT, "ArrowDodge", "Steps out of the way of arrows flying at you");
        this.registerSetting(new NumberSetting<Float>("Lookahead", "How many ticks ahead arrows are followed", 12.0F, 4.0F, 30.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Range", "Arrows further away are ignored", 24.0F, 6.0F, 64.0F, 1.0F));
    }

    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        int lookahead = (int) this.getNumberValueBySettingName("Lookahead");
        double range = this.getNumberValueBySettingName("Range");
        AABB body = player.getBoundingBox().inflate(0.35);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof AbstractArrow arrow) || arrow.getOwner() == player || arrow.distanceTo(player) > range) {
                continue;
            }
            Vec3 motion = arrow.getDeltaMovement();
            if (motion.lengthSqr() < 0.25) {
                continue;
            }
            if (willHit(arrow.position(), motion, body, lookahead)) {
                this.dodge(player, event, arrow.position(), motion);
                return;
            }
        }
    }

    private static boolean willHit(Vec3 pos, Vec3 motion, AABB body, int ticks) {
        for (int i = 0; i < ticks; i++) {
            Vec3 next = pos.add(motion);
            if (body.clip(pos, next).isPresent() || body.contains(next)) {
                return true;
            }
            pos = next;
            motion = new Vec3(motion.x, motion.y - GRAVITY, motion.z).scale(DRAG);
        }
        return false;
    }

    /** Walks at a right angle to the arrow's flight, away from the line it flies along. */
    private void dodge(LocalPlayer player, EventMoveInput event, Vec3 arrow, Vec3 motion) {
        double length = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (length < 1.0E-4) {
            return;
        }
        double sideX = -motion.z / length;
        double sideZ = motion.x / length;
        // The side you are already on, seen from the arrow's line, so each step takes you further from it.
        double lean = (player.getX() - arrow.x) * sideX + (player.getZ() - arrow.z) * sideZ;
        if (lean < 0.0) {
            sideX = -sideX;
            sideZ = -sideZ;
        }
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        event.forward = (float) (-sideX * sin + sideZ * cos);
        event.strafe = (float) (sideX * cos + sideZ * sin);
    }
}
