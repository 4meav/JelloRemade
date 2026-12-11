package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.jello.module.impl.misc.FakeForge;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * FakeForge (ServerSpoof): the brand sent to the server in the configuration phase. Upstream (FakeForge) patched
 * {@code ClientBrandRetriever.getClientModName}, which also changed crash reports and the F3 screen; this only changes
 * what the server sees.
 */
@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class ClientHandshakePacketListenerImplMixin {
	@ModifyArg(
		method = "handleLoginFinished",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/common/custom/BrandPayload;<init>(Ljava/lang/String;)V")
	)
	private String sigmaMisc$spoofBrand(String brand) {
		return FakeForge.getBrand(brand);
	}
}
