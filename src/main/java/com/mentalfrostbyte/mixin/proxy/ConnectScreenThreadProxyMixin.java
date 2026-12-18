package com.mentalfrostbyte.mixin.proxy;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.network.proxy.ProxyException;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoute;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import io.netty.channel.ChannelFuture;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.net.InetSocketAddress;
import java.util.Optional;

/**
 * The connect screen's thread ({@code ConnectScreen$1.run}): picks the join's proxy once, looks the server's name up the
 * way that proxy needs (Proxy DNS), and connects through it.
 *
 * <p>A proxy failure reaches Minecraft's own catch in {@code run}, which shows {@link ProxyException#getMessage()} on
 * the "Failed to connect" screen. Transfers keep the last join's proxy; AutoReconnect starts a new join from the same
 * server entry, so it picks the same proxy.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.ConnectScreen$1")
public abstract class ConnectScreenThreadProxyMixin {
    @Shadow
    @Final
    ServerAddress val$hostAndPort;
    @Shadow
    @Final
    ServerData val$server;
    @Shadow
    @Final
    TransferState val$transferState;

    @Unique
    private boolean jelloProxy$decided;
    @Unique
    private @Nullable ProxyRoute jelloProxy$route;

    @Unique
    private @Nullable ProxyRoute jelloProxy$route() {
        if (!this.jelloProxy$decided) {
            this.jelloProxy$decided = true;
            ProxyRoutes.noteJoinFailure(null);
            this.jelloProxy$route = ProxyRoutes.forJoin(this.val$server, this.val$hostAndPort, this.val$transferState != null);
        }
        return this.jelloProxy$route;
    }

    @WrapOperation(method = "run", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/resolver/ServerNameResolver;resolveAddress(Lnet/minecraft/client/multiplayer/resolver/ServerAddress;)Ljava/util/Optional;"))
    private Optional<ResolvedServerAddress> jelloProxy$resolve(ServerNameResolver resolver, ServerAddress address,
                                                               Operation<Optional<ResolvedServerAddress>> original) {
        ServerNameResolverAccessor parts = (ServerNameResolverAccessor) resolver;
        return ProxyRoutes.resolve(this.jelloProxy$route(), address, parts.jelloProxy$addressCheck(), parts.jelloProxy$redirectHandler(),
                () -> original.call(resolver, address));
    }

    @WrapOperation(method = "run", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/Connection;connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;"))
    private ChannelFuture jelloProxy$connect(InetSocketAddress address, EventLoopGroupHolder group, Connection connection,
                                             Operation<ChannelFuture> original) {
        ProxyRoute route = this.jelloProxy$route();
        if (route == null) {
            return original.call(address, group, connection);
        }
        try {
            ChannelFuture future = ProxyRoutes.with(route, () -> original.call(address, group, connection));
            future.addListener(done -> {
                if (!done.isSuccess() && done.cause() instanceof ProxyException failure) {
                    ProxyRoutes.noteJoinFailure(failure);
                }
            });
            return future;
        } catch (ProxyException failure) {
            ProxyRoutes.noteJoinFailure(failure);
            throw failure;
        }
    }
}
