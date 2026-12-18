package com.mentalfrostbyte.mixin.proxy;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.util.debugchart.LocalSampleLogger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.InetSocketAddress;
import java.util.Optional;

/**
 * Server list pings follow the same proxy rule as joining, so a server never sees this PC's address from a ping. The
 * legacy (pre-1.7) ping fallback dials directly with its own bootstrap, so for a proxied entry it is skipped.
 */
@Mixin(ServerStatusPinger.class)
public abstract class ServerStatusPingerProxyMixin {

    @WrapOperation(method = "pingServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/resolver/ServerNameResolver;resolveAddress(Lnet/minecraft/client/multiplayer/resolver/ServerAddress;)Ljava/util/Optional;"))
    private Optional<ResolvedServerAddress> jelloProxy$resolve(ServerNameResolver resolver, ServerAddress address,
                                                               Operation<Optional<ResolvedServerAddress>> original,
                                                               @Local(argsOnly = true) ServerData data) {
        ServerNameResolverAccessor parts = (ServerNameResolverAccessor) resolver;
        return ProxyRoutes.resolve(ProxyRoutes.forPing(data), address, parts.jelloProxy$addressCheck(), parts.jelloProxy$redirectHandler(),
                () -> original.call(resolver, address));
    }

    @WrapOperation(method = "pingServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/Connection;connectToServer(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/util/debugchart/LocalSampleLogger;)Lnet/minecraft/network/Connection;"))
    private Connection jelloProxy$connect(InetSocketAddress address, EventLoopGroupHolder group, LocalSampleLogger logger,
                                          Operation<Connection> original, @Local(argsOnly = true) ServerData data) {
        return ProxyRoutes.with(ProxyRoutes.forPing(data), () -> original.call(address, group, logger));
    }

    @Inject(method = "pingLegacyServer", at = @At("HEAD"), cancellable = true)
    private void jelloProxy$noDirectLegacyPing(InetSocketAddress address, ServerAddress rawAddress, ServerData data,
                                               EventLoopGroupHolder group, CallbackInfo ci) {
        if (ProxyRoutes.forPing(data) != null) {
            ci.cancel();
        }
    }
}
