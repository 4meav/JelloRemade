package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.world.phys.shapes.Shapes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/NoClipPhase}: blocks at or above the feet have no collision; on the ground, jump
 * moves one block up and sneak one block down (every other tick).
 * <p>Checked in game: the client walks into the wall, but a 26.x server rejects any move that collides with a block
 * the player was not already in ({@code ServerGamePacketListenerImpl.isEntityCollidingWithAnythingNew}) and keeps the
 * player at the wall face (rechecked: the client got 0.17 into a 3-thick wall, the server stayed at the face). Stays
 * {@code @InDevelopment}; the M2 harness checks that Phase and this mode stay locked.
 */
@InDevelopment
public class NoClipPhase extends Module {
    public NoClipPhase() {
        super(ModuleCategory.MOVEMENT, "NoClip", "NoClip phase");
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
