package com.mentalfrostbyte.mixin.proxy;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.network.proxy.ProxyConnector;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoute;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import io.netty.bootstrap.AbstractBootstrap;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandler;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.net.InetSocketAddress;

/**
 * Sends a client connection through its proxy. Only a call that {@link ProxyRoutes#with} marked (a join from the
 * connect screen, a server list ping) is touched; every other {@code Connection.connect} runs as before.
 *
 * <p>Minecraft's bootstrap dials the proxy instead of the server, its initializer is wrapped so the tunnel handler goes
 * first, and the future it gets back completes only once the tunnel is open. A proxy failure fails that future; there
 * is no code path that then dials the server itself.
 */
@Mixin(Connection.class)
public abstract class ConnectionProxyMixin {
    private static final String CONNECT =
            "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;";

    @WrapMethod(method = CONNECT)
    private static ChannelFuture jelloProxy$connect(InetSocketAddress address, EventLoopGroupHolder group, Connection connection,
                                                    Operation<ChannelFuture> original) {
        ProxyRoute route = ProxyRoutes.pending();
        if (route == null) {
            return original.call(address, group, connection);
        }
        ProxyRoutes.bind(connection, route);
        return ProxyConnector.connect(route, address, proxy -> original.call(proxy, group, connection));
    }

    @WrapOperation(method = CONNECT, at = @At(value = "INVOKE",
            target = "Lio/netty/bootstrap/Bootstrap;handler(Lio/netty/channel/ChannelHandler;)Lio/netty/bootstrap/AbstractBootstrap;"))
    private static AbstractBootstrap<?, ?> jelloProxy$tunnelFirst(Bootstrap bootstrap, ChannelHandler handler,
                                                                 Operation<AbstractBootstrap<?, ?>> original) {
        return original.call(bootstrap, ProxyConnector.wrapInitializer(handler));
    }
}
