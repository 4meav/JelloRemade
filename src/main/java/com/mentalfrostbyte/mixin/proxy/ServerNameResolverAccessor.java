package com.mentalfrostbyte.mixin.proxy;

import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.client.multiplayer.resolver.ServerRedirectHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Proxy DNS runs Minecraft's own blocked-server check and SRV lookup, without its name lookup. */
@Mixin(ServerNameResolver.class)
public interface ServerNameResolverAccessor {
    @Accessor("addressCheck")
    AddressCheck jelloProxy$addressCheck();

    @Accessor("redirectHandler")
    ServerRedirectHandler jelloProxy$redirectHandler();
}
