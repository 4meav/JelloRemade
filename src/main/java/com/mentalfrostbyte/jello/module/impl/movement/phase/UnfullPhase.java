package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.shapes.Shapes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code phase/UnfullPhase}: blocks at the tracked level and the one below have no collision (also a
 * slab one above, and stairs anywhere), and the player is pulled down at -2 while at that level. Jumping above it
 * raises the level by one; sneaking on a whole Y lowers it by one.
 * <p>The level is {@code floor(y)}: upstream's {@code (int) y} rounded toward zero, the same for 1.16's Y above 0
 * but one block off below Y 0 in 26.x worlds. Upstream's unused offset field is dropped.
 */
public class UnfullPhase extends Module {
    private int level;

    public UnfullPhase() {
        super(ModuleCategory.MOVEMENT, "Unfull", "Weird Hypixel VClip for some blocks");
    }

    @Override
    public void onEnable() {
        if (mc.player != null) {
            this.level = Mth.floor(mc.player.getY());
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        boolean jumping = ((LivingEntityAccessor) mc.player).sigma$isJumping();
        if (Mth.floor(mc.player.getY()) == this.level && !jumping) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -2.0, mc.player.getDeltaMovement().z);
        }

        if (mc.player.getY() > this.level && jumping && !mc.player.isShiftKeyDown()) {
            this.level++;
        }

        if (mc.player.getY() % 1.0 == 0.0 && mc.player.isShiftKeyDown()) {
            this.level--;
        }
    }

    /** Reads only (CR-M2-5). */
    @EventTarget
    public void onBlockCollision(EventBlockCollision event) {
        if (mc.level == null || event.getVoxelShape() == null) {
            return;
        }

        BlockPos pos = event.getBlockPos();
        Block block = mc.level.getBlockState(pos).getBlock();
        if (pos.getY() == this.level - 1 || pos.getY() == this.level
                || pos.getY() == this.level + 1 && block instanceof SlabBlock || block instanceof StairBlock) {
            event.setVoxelShape(Shapes.empty());
        }
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        event.cancelled = true;
    }
}
