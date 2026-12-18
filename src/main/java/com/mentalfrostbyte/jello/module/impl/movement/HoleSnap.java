package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.HoleESP;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Pulls you into the nearest safe hole (bedrock or obsidian on all four sides and below, the holes HoleESP shows)
 * that is lower than your feet and within "Range": moves over its centre at "Speed", lets you drop in, then turns
 * itself off. Gives up when there is no hole or the way is blocked for a second.
 */
public class HoleSnap extends Module {
    private static final int STUCK_TICKS = 20;

    private BlockPos hole;
    private int stuckTicks;

    public HoleSnap() {
        super(ModuleCategory.MOVEMENT, "HoleSnap", "Pulls you into a safe hole");
        this.registerSetting(new NumberSetting<>("Range", "How far to look for a hole", 4.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(new NumberSetting<>("Speed", "Speed towards the hole", 0.3F, 0.1F, 1.0F, 0.05F));
    }

    @Override
    public void onEnable() {
        this.stuckTicks = 0;
        this.hole = mc.player == null ? null : this.findHole();
        if (mc.player != null && this.hole == null) {
            this.stop(JelloText.t("modtext.holesnap.noHole", "No safe hole in range"));
        }
    }

    @Override
    public void onDisable() {
        this.hole = null;
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null || this.hole == null) {
            return;
        }

        if (HoleESP.holeKind(mc.level, this.hole) == null) {
            this.stop(JelloText.t("modtext.holesnap.holeGone", "The hole is gone"));
            return;
        }

        double dx = this.hole.getX() + 0.5 - mc.player.getX();
        double dz = this.hole.getZ() + 0.5 - mc.player.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (mc.player.blockPosition().equals(this.hole) && mc.player.onGround()) {
            this.setEnabled(false);
            return;
        }

        double speed = Math.min(this.getNumberValueBySettingName("Speed"), distance);
        double x = distance < 1.0E-3 ? 0.0 : dx / distance * speed;
        double z = distance < 1.0E-3 ? 0.0 : dz / distance * speed;
        event.setX(x);
        event.setZ(z);
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(x, motion.y, z);

        if (mc.player.horizontalCollision && distance > 0.1) {
            if (++this.stuckTicks > STUCK_TICKS) {
                this.stop(JelloText.t("modtext.holesnap.blocked", "The way to the hole is blocked"));
            }
        } else {
            this.stuckTicks = 0;
        }
    }

    /** The closest hole lower than the player's feet, within range horizontally and below. */
    private BlockPos findHole() {
        int range = (int) this.getNumberValueBySettingName("Range");
        BlockPos feet = mc.player.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dy = -range; dy <= 0; dy++) {
            for (int dx = -range; dx <= range; dx++) {
                for (int dz = -range; dz <= range; dz++) {
                    BlockPos pos = feet.offset(dx, dy, dz);
                    if (pos.getY() >= Mth.floor(mc.player.getY()) && !pos.equals(feet)) {
                        continue;
                    }

                    if (HoleESP.holeKind(mc.level, pos) == null) {
                        continue;
                    }

                    double distance = pos.distToCenterSqr(mc.player.position());
                    if (distance < bestDistance) {
                        best = pos;
                        bestDistance = distance;
                    }
                }
            }
        }

        return best;
    }

    private void stop(String reason) {
        if (Client.getInstance().notificationManager != null) {
            Client.getInstance().notificationManager.send("HoleSnap", reason);
        }
        this.setEnabled(false);
    }
}
