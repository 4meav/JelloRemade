package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.world.phys.shapes.Shapes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/MinibloxPhase}, the same as NoClip: blocks at or above the feet have no collision; on
 * the ground, jump moves one block up and sneak one block down (every other tick).
 * <p>Stays {@code @InDevelopment}: Miniblox is a browser game, not a Java Edition server, and against a 26.x server
 * this does what NoClip does, which the server sends back ({@link NoClipPhase}).
 */
@InDevelopment
public class MinibloxPhase extends Module {
    public MinibloxPhase() {
        super(ModuleCategory.MOVEMENT, "Miniblox", "Phase for Miniblox");
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        event.cancelled = true;
    }

    /** Reads only (CR-M2-5). */
    @EventTarget
    public void onBlockCollision(EventBlockCollision event) {
        if (mc.player != null && event.getBlockPos().getY() >= mc.player.getY()) {
            event.setVoxelShape(Shapes.empty());
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        LivingEntityAccessor accessor = (LivingEntityAccessor) mc.player;
        accessor.sigma$setNoJumpDelay(3);
        if (mc.player.tickCount % 2 != 0 || !mc.player.onGround()) {
            return;
        }

        if (accessor.sigma$isJumping()) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() + 1.0, mc.player.getZ());
        } else if (mc.player.isShiftKeyDown()) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ());
        }
    }
}
