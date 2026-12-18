package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

/**
 * Per-server profiles: joining a server (or a singleplayer world) that a profile's server rules match switches to that
 * profile; leaving restores the profile that was active before the join (also when the user switched by hand while
 * on the server: the server's profiles stay with the server). A user
 * with no rules sees nothing (off by default). Jello flavours only; the client mode itself never changes.
 * <p>The switch happens at the join, so the modules are right from the first tick; its toast waits until the world
 * is on screen (the join fires behind the loading screen, which would hide a toast that lasts four seconds).
 * <p>The state is per connection and not saved: after a crash the auto-switched profile simply stays current.
 */
public final class ProfileAutoSwitch {
    /** What the switcher works on; {@link #live()} is the game's profile manager. */
    interface Profiles {
        /** The current profile, or null when profiles are off (no mode picked, Classic). */
        @Nullable Profile current();

        @Nullable Profile byName(String name);

        @Nullable Profile forServer(String target);

        /** Loads the profile, without a toast. */
        void load(Profile profile);

        /** The "Profile: name" toast. */
        void toast(Profile profile, String reason);
    }

    private static final ProfileAutoSwitch INSTANCE = new ProfileAutoSwitch(live());
    private static boolean installed;

    private final Profiles profiles;
    /** The profile active before the first switch of this connection; null when nothing was switched. */
    private @Nullable String restoreTo;
    /** The profile the last join switched to. */
    private @Nullable String switchedTo;
    private @Nullable String joined;
    private @Nullable Profile toastProfile;
    private @Nullable String toastReason;

    ProfileAutoSwitch(Profiles profiles) {
        this.profiles = profiles;
    }

    public static ProfileAutoSwitch get() {
        return INSTANCE;
    }

    /** Registers the join and leave listeners once (from the game's {@link ProfileManager}). */
    static void install() {
        if (installed) {
            return;
        }
        installed = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> onClientThread(minecraft, () -> INSTANCE.onJoin(target(minecraft))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> onClientThread(minecraft, INSTANCE::onLeave));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            if (minecraft.level != null && minecraft.player != null && !(minecraft.gui.screen() instanceof LevelLoadingScreen)) {
                INSTANCE.onWorldShown();
            }
        });
    }

    /** {@link ProfileRules#SINGLEPLAYER}, the server address, or null when neither is known. */
    public static @Nullable String target(Minecraft minecraft) {
        if (minecraft.hasSingleplayerServer()) {
            return ProfileRules.SINGLEPLAYER;
        }
        ServerData server = minecraft.getCurrentServer();
        return server != null ? server.ip : null;
    }

    private static void onClientThread(Minecraft minecraft, Runnable action) {
        if (minecraft.isSameThread()) {
            action.run();
        } else {
            minecraft.execute(action);
        }
    }

    /** A connection reached the play state ({@code target}: an address or {@link ProfileRules#SINGLEPLAYER}). */
    void onJoin(@Nullable String target) {
        Profile current = this.profiles.current();
        if (target == null || current == null) {
            return;
        }
        Profile match = this.profiles.forServer(target);
        if (match == null || match == current) {
            return;
        }
        if (this.switchedTo == null) {
            this.restoreTo = current.profileName;
        }
        this.switchedTo = match.profileName;
        this.joined = target;
        this.profiles.load(match);
        this.toastProfile = match;
        this.toastReason = ProfileRules.SINGLEPLAYER.equals(target)
                ? JelloText.t("notify.profile.singleplayer", "Singleplayer")
                : JelloText.t("notify.profile.joined", "Joined {0}", target);
    }

    /** The world is on screen: shows the toast of the join's switch, if any. */
    void onWorldShown() {
        Profile profile = this.toastProfile;
        if (profile != null) {
            this.toastProfile = null;
            this.profiles.toast(profile, this.toastReason);
        }
    }

    /** The connection closed: back to the profile from before the join, if the join switched profile. */
    void onLeave() {
        String restore = this.restoreTo;
        String auto = this.switchedTo;
        String left = this.joined;
        this.restoreTo = null;
        this.switchedTo = null;
        this.joined = null;
        this.toastProfile = null;
        Profile current = this.profiles.current();
        if (restore == null || auto == null || current == null) {
            return;
        }
        Profile previous = this.profiles.byName(restore);
        if (previous != null && previous != current) {
            this.profiles.load(previous);
            this.profiles.toast(previous, ProfileRules.SINGLEPLAYER.equals(left)
                    ? JelloText.t("notify.profile.leftSingleplayer", "Left singleplayer")
                    : JelloText.t("notify.profile.left", "Left {0}", left));
        }
    }

    private static Profiles live() {
        return new Profiles() {
            private @Nullable ProfileManager manager() {
                Client client = Client.getInstance();
                return client.clientMode != null && client.clientMode.isJello() ? ProfileManager.current() : null;
            }

            @Override
            public @Nullable Profile current() {
                ProfileManager manager = this.manager();
                return manager != null ? manager.getCurrentConfig() : null;
            }

            @Override
            public @Nullable Profile byName(String name) {
                ProfileManager manager = this.manager();
                return manager != null ? manager.getConfigByName(name) : null;
            }

            @Override
            public @Nullable Profile forServer(String target) {
                ProfileManager manager = this.manager();
                return manager != null ? manager.findForServer(target) : null;
            }

            @Override
            public void load(Profile profile) {
                ProfileManager manager = this.manager();
                if (manager != null) {
                    manager.loadConfig(profile);
                }
            }

            @Override
            public void toast(Profile profile, String reason) {
                ProfileManager.toast(profile, reason);
            }
        };
    }
}
