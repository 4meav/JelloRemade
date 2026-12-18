package com.mentalfrostbyte.mixin.proxy;

import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Proxy DNS runs Minecraft's own blocked-server check, without any lookup. */
@Mixin(ServerNameResolver.class)
public interface ServerNameResolverAccessor {
    @Accessor("addressCheck")
    AddressCheck jelloProxy$addressCheck();
}
