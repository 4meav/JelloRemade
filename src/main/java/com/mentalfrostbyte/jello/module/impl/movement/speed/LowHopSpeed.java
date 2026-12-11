package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.impl.movement.TargetStrafe;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code speed/LowHopSpeed}: 0.2-high hops, a full 0.42 jump near an edge so the player clears it.
 * Upstream's EventStep handler only reset an unused counter and is not ported.
 */
@InDevelopment
public class LowHopSpeed extends Module {
    private double moveSpeed;

    public LowHopSpeed() {
        super(ModuleCategory.MOVEMENT, "LowHop", "Low-hop speed");
        this.registerSetting(new BooleanSetting("Low TargetStrafe", "keeps lowhopping when using space to targetstrafe", true));
    }

    @Override
    public void onEnable() {
        this.moveSpeed = mc.player.getDeltaMovement().horizontalDistance();
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player.isInWater() || mc.player.onClimbable()) {
            if (this.getBooleanValueFromSettingName("Low TargetStrafe") && Client.getInstance().isModuleEnabled(TargetStrafe.class)) {
                this.setY(event, 0.2);
            }
            return;
        }

        if (mc.player.onGround()) {
            this.moveSpeed *= 1.05;
            boolean edge = this.isNearEdge() && !Client.getInstance().isModuleEnabled(BlockFly.class);
            this.setY(event, edge ? 0.42 : 0.2);
        } else {
            this.moveSpeed = Math.max(MovementUtil.lowHopSpeed(), this.moveSpeed * 0.98);
        }

        MoveEvents.setMotion(event, this.moveSpeed);
    }

    private void setY(EventMove event, double y) {
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, y, motion.z);
        event.setY(y);
    }

    private boolean isNearEdge() {
        BlockPos pos = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ());
        return mc.level.isEmptyBlock(pos.east()) || mc.level.isEmptyBlock(pos.west())
                || mc.level.isEmptyBlock(pos.north()) || mc.level.isEmptyBlock(pos.south());
    }
}
