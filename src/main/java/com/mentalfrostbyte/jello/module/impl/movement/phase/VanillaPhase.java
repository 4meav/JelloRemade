package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import com.mentalfrostbyte.jello.util.system.other.SimpleEntryPair;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/VanillaPhase}: against a wall, reports a position a hair inside it (1.0E-6, or
 * upstream's 0.0625 on 1.8 servers through ViaFabricPlus), then pushes through at 1.7.
 */
@InDevelopment
public class VanillaPhase extends Module {
    public VanillaPhase() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla phase");
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && mc.player.horizontalCollision) {
            setXZ(event, PlayerUtil.findCollisionDirection(1.0E-4), MovementVersions.phaseInset(ViaCompat.targetVersion()));
        }
    }

    /** Moves the reported X or Z (by the wall's axis) to the wall face, rounded, plus {@code inset} into the wall. */
    public static void setXZ(EventMotion event, SimpleEntryPair<Direction, Vec3> wall, double inset) {
        Direction side = wall.getKey();
        Vec3 face = wall.getValue();
        if (side.getAxis() == Direction.Axis.X) {
            event.setX(Math.round((face.x + 1.1921022E-8) * 10000.0) / 10000.0 + side.getStepX() * inset);
        } else {
            event.setZ(Math.round((face.z + 1.1921022E-8) * 10000.0) / 10000.0 + side.getStepZ() * inset);
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player.horizontalCollision || PlayerUtil.isCollidingWithSurroundingBlocks()) {
            MovementUtil.setMotion(event, 0.0);
            MovementUtil.movePlayerInDirection(1.7);
        }
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        event.cancelled = true;
    }
}
