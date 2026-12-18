package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.MusicSources;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.music.spotify.HttpSpotifyWebApi;
import com.mentalfrostbyte.jello.music.spotify.SpotifyConfig;
import com.mentalfrostbyte.jello.music.spotify.SpotifyEndpoints;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.SpotifyWebApi;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import com.mentalfrostbyte.jello.util.vault.TokenVault;
import com.mojang.blaze3d.Blaze3D;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;

/**
 * Where the client meets {@link SpotifyRemote}: it makes the remote, points the sign-in page at the system browser,
 * turns the remote's notices into toasts and tells it when the game window is in the background.
 *
 * <p>Spotify is <b>Experimental</b> and sits behind {@link BuiltInFeature#SPOTIFY}: with the switch off, or in No
 * Addons, {@link #active()} is null, so no surface shows Spotify and the remote makes no calls (its {@code enabled}
 * check is the same test). The sign-in stays in the vault while the switch is off.
 */
public final class SpotifyHub {
    private static final Logger LOGGER = LogManager.getLogger("Jello Spotify");
    private static volatile @Nullable SpotifyRemote remote;
    private static boolean hooked;

    private SpotifyHub() {
    }

    /** True when Spotify may run now: the switch is on and the client is in Jello or Jello Legit. */
    public static boolean allowed() {
        if (!BuiltInFeature.SPOTIFY.isEnabled()) {
            return false;
        }
        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello();
    }

    /**
     * True while Jello Studio plays a replay or photographs a screen for a video: Spotify's song, art and controls stay
     * out of videos and saved pictures (Developer Policy III.6 and III.9), so every Spotify surface hides.
     */
    public static boolean offCamera() {
        return com.mentalfrostbyte.jello.studio.play.Director.active() != null
                || com.mentalfrostbyte.jello.studio.play.PlaneCapture.busy();
    }

    /** The remote when Spotify may run, else null. Makes it on first use. */
    public static @Nullable SpotifyRemote active() {
        return allowed() ? get() : null;
    }

    /** The remote whatever the switch says (the Music page shows the sign-in state), made on first use. */
    public static synchronized SpotifyRemote get() {
        SpotifyRemote r = remote;
        if (r == null) {
            r = create();
            remote = r;
        }
        return r;
    }

    private static SpotifyRemote create() {
        SpotifyRemote r;
        if (CaptureRunner.ENABLED) {
            // captures never reach Spotify or the vault; a capture command installs the demo backend
            r = demoRemote(new DemoSpotifyApi());
        } else {
            Path file = Client.getInstance().file.toPath().resolve("music").resolve("spotify.json");
            SpotifyConfig config = new SpotifyConfig(file).load();
            TokenVault vault = TokenVault.open("Jello Spotify", "Jello: Spotify sign-in");
            r = new SpotifyRemote(config, vault, SpotifyEndpoints.standard(), HttpSpotifyWebApi.newHttpClient(), System::currentTimeMillis,
                    SpotifyHub::allowed);
        }
        wire(r);
        r.start();
        hook();
        return r;
    }

    /** A remote over {@code api} with nothing saved anywhere (captures and the dev harness). */
    public static SpotifyRemote demoRemote(SpotifyWebApi api) {
        SpotifyConfig config = SpotifyConfig.inMemory();
        config.setClientId("4f9c2a8d0b6e41c3a5d7f1e2b9c07e21");
        config.setAccount("Juno");
        MemoryVault vault = new MemoryVault();
        vault.write("Jello/spotify/" + config.clientId(), "demo");
        return new SpotifyRemote(config, vault, new com.mentalfrostbyte.jello.music.spotify.SpotifyAuth(
                SpotifyEndpoints.standard(), HttpSpotifyWebApi.newHttpClient(), System::currentTimeMillis), t -> api, System::currentTimeMillis,
                SpotifyHub::allowed);
    }

    /** Swaps in another remote (captures); the old one is stopped. */
    public static synchronized void install(SpotifyRemote replacement) {
        SpotifyRemote old = remote;
        if (old != null && old != replacement) {
            old.shutdown();
        }
        wire(replacement);
        replacement.start();
        remote = replacement;
        hook();
    }

    private static void wire(SpotifyRemote r) {
        r.setOpener(SpotifyHub::open);
        r.setListener(SpotifyHub::notice);
    }

    private static synchronized void hook() {
        if (hooked) {
            return;
        }
        hooked = true;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            SpotifyRemote r = remote;
            if (r != null) {
                r.focus(mc.isWindowActive());
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            SpotifyRemote r = remote;
            if (r != null) {
                r.shutdown();
            }
        });
    }

    /** Opens a page in the system browser. */
    public static void open(String url) {
        try {
            Blaze3D.openUri(URI.create(url));
        } catch (RuntimeException e) {
            LOGGER.warn("Could not open the browser: {}", e.getClass().getSimpleName());
        }
    }

    /** Copies text to the clipboard (the redirect URI). */
    public static void copy(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.keyboardHandler.setClipboard(text);
        }
    }

    /** True when the HUD (corner, pill, toast) shows Spotify. */
    public static boolean showInHud() {
        SpotifyRemote r = active();
        return r != null && r.config().showInHud() && MusicSources.spotifyActive();
    }

    // ---- toasts ----

    /** Captures only: shows the toast the remote would post for {@code notice}. */
    public static void toast(SpotifyRemote.Notice notice, @Nullable Track track, long seconds) {
        notice(notice, track, seconds);
    }

    /** From the API thread: toasts with art wait for it (or its failure), then post on the render thread. */
    private static void notice(SpotifyRemote.Notice notice, @Nullable Track track, long seconds) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || offCamera()) {
            return;
        }
        if (track != null) {
            SpotifyArt.whenLoaded(track.artUrl(64), () -> post(notice, track, seconds));
        } else {
            mc.execute(() -> post(notice, null, seconds));
        }
    }

    private static void post(SpotifyRemote.Notice notice, @Nullable Track track, long seconds) {
        if (!allowed()) {
            return;
        }
        Client client = Client.getInstance();
        if (client == null || client.notificationManager == null) {
            return;
        }
        Notice n = switch (notice) {
            case NOW_PLAYING -> {
                if (!showInHud() || track == null) {
                    yield null;
                }
                String line = track.artistLine().isEmpty() ? track.name() : track.artistLine() + " - " + track.name();
                yield withArt(Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.nowPlaying", "Now Playing"), line).toastMs(7000), track);
            }
            case LIKED -> track == null ? null : withArt(Notice.of(NoticeKind.GENERAL,
                    JelloText.t("spotify.toast.liked", "Added to Liked Songs"), line(track)), track);
            case UNLIKED -> track == null ? null : withArt(Notice.of(NoticeKind.GENERAL,
                    JelloText.t("spotify.toast.unliked", "Removed from Liked Songs"), line(track)), track);
            case NO_DEVICE -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.noDevice", "No Spotify device"),
                    JelloText.t("spotify.toast.noDevice.detail", "Open Spotify on your PC or phone, then try again"));
            case PREMIUM -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.premium", "Playback control needs Premium"),
                    JelloText.t("spotify.toast.premium.detail", "Jello shows what's playing; control it in Spotify"));
            case RESTRICTED -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.restricted", "Can't control this device"),
                    JelloText.t("spotify.toast.restricted.detail", "Spotify doesn't let apps control it; use Spotify there"));
            case BUSY -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.busy", "Spotify is busy"),
                    JelloText.t("spotify.toast.busy.detail", "Too many requests. Jello tries again in {0} s", seconds));
            case QUOTA -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.quota", "Spotify limit reached"),
                    JelloText.t("spotify.toast.quota.detail", "Your Spotify app used its quota; Jello waits, then tries again"));
            case SIGNED_OUT -> Notice.of(NoticeKind.GENERAL, JelloText.t("spotify.toast.signedOut", "Spotify signed out"),
                    JelloText.t("spotify.toast.signedOut.detail", "Sign in again in Jello Settings › Music"));
        };
        if (n != null) {
            client.notificationManager.post(n);
        }
    }

    private static String line(Track track) {
        return track.artistLine().isEmpty() ? track.name() : track.name() + " · " + track.artistLine();
    }

    /** The song's art as the toast's icon (when it is loaded), and the Spotify icon at the toast's right. */
    private static Notice withArt(Notice n, Track track) {
        var texture = SpotifyArt.texture(track.artUrl(64));
        if (texture != null) {
            n.icon(texture);
        }
        n.badge = SpotifyMarks::drawIcon;
        return n;
    }
}
