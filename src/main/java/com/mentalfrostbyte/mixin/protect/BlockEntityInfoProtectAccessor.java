package com.mentalfrostbyte.mixin.protect;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Optional;

/** AntiCrash: clears an oversized block entity tag (a sign) inside a received chunk packet. */
@Mixin(targets = "net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData$BlockEntityInfo")
public interface BlockEntityInfoProtectAccessor {
    @Accessor("type")
    BlockEntityType<?> sigmaProtect$type();

    @Accessor("tag")
    Optional<CompoundTag> sigmaProtect$tag();

    @Mutable
    @Accessor("tag")
    void sigmaProtect$setTag(Optional<CompoundTag> tag);
}
