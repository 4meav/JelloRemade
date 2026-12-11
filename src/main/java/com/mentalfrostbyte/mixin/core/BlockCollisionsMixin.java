package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E15 {@link EventBlockCollision}: each block collision shape looked up for the <b>local player</b>, in
 * {@code BlockCollisions#computeNext}. That covers every collision query for the player (moves on any number of axes,
 * edge and pose checks), where the old hook only saw single-axis sweeps. It fires on the thread that queries, which
 * for the local player is the render (main) thread; other entities, the singleplayer server and other threads never
 * fire it.
 * <p>
 * {@code getBlockPos()} is vanilla's mutable cursor, as before: copy it ({@code immutable()}) to keep it.
 * {@code setVoxelShape} replaces the shape (in block-local coordinates; null means empty).
 */
@Mixin(BlockCollisions.class)
public abstract class BlockCollisionsMixin {

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/shapes/CollisionContext;getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/CollisionGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape sigma$blockCollision(CollisionContext context, BlockState state, CollisionGetter level, BlockPos pos, Operation<VoxelShape> original) {
        VoxelShape shape = original.call(context, state, level, pos);
        if (context instanceof EntityCollisionContext entityContext
                && entityContext.getEntity() instanceof LocalPlayer
                && EventBus.hasListeners(EventBlockCollision.class)) {
            EventBlockCollision event = new EventBlockCollision(pos, shape);
            EventBus.call(event);
            return event.getVoxelShape();
        }
        return shape;
    }
}
