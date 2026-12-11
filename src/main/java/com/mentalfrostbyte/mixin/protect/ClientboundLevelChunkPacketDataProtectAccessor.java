package com.mentalfrostbyte.mixin.protect;

import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** AntiCrash: the block entities of a received chunk ({@code BlockEntityInfo} is package-private, hence {@code List<?>}). */
@Mixin(ClientboundLevelChunkPacketData.class)
public interface ClientboundLevelChunkPacketDataProtectAccessor {
    @Accessor("blockEntitiesData")
    List<?> sigmaProtect$blockEntities();
}
