package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The block under the crosshair, far beyond reach (H key, "What I look at").
 *
 * @param block     the block looked at
 * @param stand     where a goto ends: the first free spot on or next to it
 * @param blockId   its block id ("minecraft:deepslate_diamond_ore"), for Alt H "mine this kind"
 * @param dimension the player's dimension
 * @param distance  straight-line blocks from the eyes
 */
public record LookTarget(BlockPos block, BlockPos stand, String blockId, ResourceKey<Level> dimension, double distance) {
}
