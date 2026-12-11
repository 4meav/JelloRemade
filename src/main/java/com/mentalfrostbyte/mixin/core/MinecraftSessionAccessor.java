package com.mentalfrostbyte.mixin.core;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.realmsclient.gui.RealmsDataFetcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.telemetry.ClientTelemetryManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.net.Proxy;
import java.util.concurrent.CompletableFuture;

/** The session-bound fields of {@link Minecraft}, for {@code SessionAccess.swap} (C11). */
@Mixin(Minecraft.class)
public interface MinecraftSessionAccessor {

    @Accessor("proxy")
    Proxy sigma$getProxy();

    @Accessor("offlineDeveloperMode")
    boolean sigma$isOfflineDeveloperMode();

    @Mutable
    @Accessor("user")
    void sigma$setUser(User user);

    @Mutable
    @Accessor("profileFuture")
    void sigma$setProfileFuture(CompletableFuture<ProfileResult> profileFuture);

    @Mutable
    @Accessor("userApiService")
    void sigma$setUserApiService(UserApiService userApiService);

    @Mutable
    @Accessor("userPropertiesFuture")
    void sigma$setUserPropertiesFuture(CompletableFuture<UserApiService.UserProperties> userPropertiesFuture);

    @Mutable
    @Accessor("playerSocialManager")
    void sigma$setPlayerSocialManager(PlayerSocialManager playerSocialManager);

    @Accessor("remoteFriendListUpdateHandler")
    RemoteFriendListUpdateHandler sigma$getRemoteFriendListUpdateHandler();

    @Mutable
    @Accessor("remoteFriendListUpdateHandler")
    void sigma$setRemoteFriendListUpdateHandler(RemoteFriendListUpdateHandler handler);

    @Accessor("telemetryManager")
    ClientTelemetryManager sigma$getTelemetryManager();

    @Mutable
    @Accessor("telemetryManager")
    void sigma$setTelemetryManager(ClientTelemetryManager telemetryManager);

    @Mutable
    @Accessor("profileKeyPairManager")
    void sigma$setProfileKeyPairManager(ProfileKeyPairManager profileKeyPairManager);

    @Mutable
    @Accessor("realmsDataFetcher")
    void sigma$setRealmsDataFetcher(RealmsDataFetcher realmsDataFetcher);

    @Accessor("reportingContext")
    void sigma$setReportingContext(ReportingContext reportingContext);
}
