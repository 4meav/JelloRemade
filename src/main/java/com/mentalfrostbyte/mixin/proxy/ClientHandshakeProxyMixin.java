package com.mentalfrostbyte.mixin.proxy;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoute;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import com.mentalfrostbyte.jello.network.proxy.ProxySessionJoin;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.minecraft.SessionService;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

/**
 * A login through a proxy sends its Mojang session join through the same proxy ({@link ProxySessionJoin}). A direct
 * connection joins as before.
 */
@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class ClientHandshakeProxyMixin {
    @Shadow
    @Final
    private Connection connection;

    @WrapOperation(method = "authenticateServer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/authlib/minecraft/SessionService;joinServer(Ljava/util/UUID;Ljava/lang/String;Ljava/lang/String;)V"))
    private void jelloProxy$joinThroughProxy(SessionService service, UUID profile, String accessToken, String serverId,
                                             Operation<Void> original) throws AuthenticationException {
        ProxyRoute route = ProxyRoutes.of(this.connection);
        if (route == null) {
            original.call(service, profile, accessToken, serverId);
            return;
        }
        ProxySessionJoin.join(route, service, profile, accessToken, serverId);
    }
}
