package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/FullBlockPhase}: against a wall, a tiny step into it; once inside, pushes through at
 * 0.617 and reports the player as moving so a position packet goes out every tick. The pushes replace the motion,
 * so they take effect from the next tick, as upstream (CR-M2-8).
 */
@InDevelopment
public class FullBlockPhase extends Module {
    public FullBlockPhase() {
        super(ModuleCategory.MOVEMENT, "FullBlock", "Basic phase");
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && PlayerUtil.isCollidingWithSurroundingBlocks()) {
            event.setMoving(true);
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (PlayerUtil.isCollidingWithSurroundingBlocks()) {
            MovementUtil.movePlayerInDirection(0.617);
        } else if (mc.player.horizontalCollision) {
            MoveEvents.setMotion(event, 0.0);
            MovementUtil.movePlayerInDirection(1.1920931E-8);
        }
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        event.cancelled = true;
    }
}
