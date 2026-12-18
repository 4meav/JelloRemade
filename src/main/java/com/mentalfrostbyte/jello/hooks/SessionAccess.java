package com.mentalfrostbyte.jello.hooks;

import com.mentalfrostbyte.mixin.core.MinecraftSessionAccessor;
import com.mentalfrostbyte.mixin.core.RealmsClientAccessor;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.services.FriendsService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.realmsclient.client.RealmsClient;
import com.mojang.realmsclient.gui.RealmsDataFetcher;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportEnvironment;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.telemetry.ClientTelemetryManager;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;

/**
 * C11: switches the game to another account (the alt manager's login). 26.3's {@code Minecraft.user} is final and the
 * services built from it at startup keep the old session, so {@link #swap} rebuilds each of them the way
 * {@code Minecraft.<init>} does:
 * <ul>
 *   <li>the user, its profile and user properties (chat and multiplayer permissions)</li>
 *   <li>the user API service, chat-signing profile keys, telemetry and the chat-report context</li>
 *   <li>the friends service, friend-list updater and social manager</li>
 *   <li>the Realms client and data fetcher</li>
 * </ul>
 * An account with no access token (an offline name) gets the offline services, as the game does in offline mode.
 * <p>
 * Render thread only ({@code Minecraft.getInstance().executeBlocking(() -> SessionAccess.swap(user))}). Swap while
 * disconnected: a live connection keeps the session it logged in with.
 */
public final class SessionAccess {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Session");

    private SessionAccess() {
    }

    public static void swap(User user) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.isSameThread()) {
            throw new IllegalStateException("SessionAccess.swap must run on the render thread");
        }

        MinecraftSessionAccessor access = (MinecraftSessionAccessor) minecraft;
        boolean offline = access.sigma$isOfflineDeveloperMode() || user.getAccessToken() == null || user.getAccessToken().isBlank();
        MinecraftServicesDiscoveryService discovery = offline
                // 26.4: the discovery service takes the game version, as Minecraft's constructor passes it.
                ? MinecraftServicesDiscoveryService.createOffline(access.sigma$getProxy(), SharedConstants.getCurrentVersion().id())
                : MinecraftServicesDiscoveryService.create(access.sigma$getProxy(), true, SharedConstants.getCurrentVersion().id());

        access.sigma$setUser(user);
        access.sigma$setProfileFuture(offline
                ? CompletableFuture.completedFuture(null)
                : CompletableFuture.<ProfileResult>supplyAsync(() -> minecraft.services().sessionService().fetchProfile(user.getProfileId(), true), Util.nonCriticalIoPool()));

        UserApiService userApi = offline ? UserApiService.OFFLINE : discovery.createUserApiService(user.getAccessToken());
        access.sigma$setUserApiService(userApi);
        access.sigma$setUserPropertiesFuture(CompletableFuture.supplyAsync(() -> {
            try {
                return userApi.fetchProperties();
            } catch (AuthenticationException exception) {
                LOGGER.error("Failed to fetch user properties", exception);
                return UserApiService.OFFLINE_PROPERTIES;
            }
        }, Util.nonCriticalIoPool()));

        RemoteFriendListUpdateHandler oldFriends = access.sigma$getRemoteFriendListUpdateHandler();
        if (oldFriends != null) {
            oldFriends.close();
        }
        FriendsService friendsService = discovery.createFriendsService(offline ? "" : user.getAccessToken());
        RemoteFriendListUpdateHandler friends = new RemoteFriendListUpdateHandler(friendsService, minecraft);
        access.sigma$setRemoteFriendListUpdateHandler(friends);
        PlayerSocialManager socialManager = new PlayerSocialManager(minecraft, userApi, friendsService, friends);
        access.sigma$setPlayerSocialManager(socialManager);
        if (socialManager.isFriendListEnabled()) {
            friends.start();
        }

        ClientTelemetryManager oldTelemetry = access.sigma$getTelemetryManager();
        if (oldTelemetry != null) {
            oldTelemetry.close();
        }
        access.sigma$setTelemetryManager(new ClientTelemetryManager(minecraft, userApi, user));
        access.sigma$setProfileKeyPairManager(offline
                ? ProfileKeyPairManager.EMPTY_KEY_MANAGER
                : ProfileKeyPairManager.create(userApi, user, minecraft.gameDirectory.toPath()));
        access.sigma$setReportingContext(ReportingContext.create(ReportEnvironment.local(), userApi));

        RealmsClientAccessor.sigma$setInstance(null);
        access.sigma$setRealmsDataFetcher(new RealmsDataFetcher(RealmsClient.getOrCreate(minecraft)));

        LOGGER.info("Setting user: {}", user.getName());
    }
}
