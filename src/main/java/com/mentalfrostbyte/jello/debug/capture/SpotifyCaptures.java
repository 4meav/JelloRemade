package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.SpotifyLibraryView;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.MusicPage;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.SpotifyConnectScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.MusicSources;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote.SignIn;
import com.mentalfrostbyte.jello.music.spotify.client.DemoSpotifyApi;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;

import java.util.Locale;

/**
 * Capture commands for Spotify ({@code spotify <what>}), over the made-up account of {@link DemoSpotifyApi}: no network,
 * no sign-in, nothing saved.
 * <ul>
 *   <li>{@code spotify demo}: the demo account, signed in, and the player switched to Spotify</li>
 *   <li>{@code spotify source jello|spotify}: switches the player</li>
 *   <li>{@code spotify switch on|off}: Jello's Spotify switch (the built-in feature)</li>
 *   <li>{@code spotify paused}, {@code spotify device <name>}, {@code spotify podcast}, {@code spotify nothing [off]}:
 *       what the demo account plays</li>
 *   <li>{@code spotify premium off}: a Free account (view only); {@code spotify premium on} undoes it</li>
 *   <li>{@code spotify signout}, {@code spotify setup}: signed out (the Client ID kept), or not set up at all</li>
 *   <li>{@code spotify signin waiting|connected|premium|failed <REDIRECT|TIMEOUT|...> [Spotify's words]}: the connect
 *       sheet's state, without signing in</li>
 *   <li>{@code spotify sheet setup|progress|privacy}: opens the connect sheet over the screen showing</li>
 *   <li>{@code spotify settings}: Jello Settings at Music</li>
 *   <li>{@code spotify toast <NOTICE> [seconds]}: a Spotify toast (NOW_PLAYING, LIKED, NO_DEVICE, BUSY, ...)</li>
 *   <li>{@code spotify column devices|sources}: Now Playing's "Play on" or "Play from"</li>
 *   <li>{@code spotify library liked|recent|playlist <n>|search <words>}: what the Click GUI panel's Spotify side shows</li>
 *   <li>{@code spotify gamemusic}: logs whether Minecraft's music is held for Spotify, and what the game plays</li>
 * </ul>
 */
final class SpotifyCaptures {
    private static DemoSpotifyApi api;

    private SpotifyCaptures() {
    }

    static void run(String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1].trim() : "";
        switch (a[0]) {
            case "demo" -> {
                api = new DemoSpotifyApi();
                SpotifyHub.install(SpotifyHub.demoRemote(api));
                MusicSources.use(MusicSources.SPOTIFY);
            }
            case "source" -> MusicSources.use(rest);
            case "switch" -> com.mentalfrostbyte.jello.features.BuiltInFeature.SPOTIFY.setEnabled(rest.equals("on"));
            case "paused" -> api().pausedAt(84_000);
            case "device" -> api().playOn(rest);
            case "podcast" -> api().podcast(!rest.equals("off"));
            case "nothing" -> api().nothingPlaying(!rest.equals("off"));
            case "premium" -> {
                boolean off = rest.equals("off");
                api().premium(!off);
                if (off) {
                    remote().acceptViewOnly();
                }
            }
            case "signout" -> remote().disconnect();
            case "setup" -> {
                remote().config().setClientId("");
                remote().disconnect();
            }
            case "signin" -> {
                String[] s = rest.split("\\s+", 3);
                SignIn.Step step = SignIn.Step.valueOf(s[0].toUpperCase(Locale.ROOT));
                SignIn.Failure failure = s.length > 1 ? SignIn.Failure.valueOf(s[1].toUpperCase(Locale.ROOT)) : SignIn.Failure.OTHER;
                remote().showSignIn(step, failure, s.length > 2 ? s[2] : "");
            }
            case "sheet" -> SpotifyConnectScreen.open(SpotifyConnectScreen.View.valueOf(rest.toUpperCase(Locale.ROOT)));
            case "settings" -> MusicPage.openSettings();
            case "library" -> SpotifyLibraryView.capture(rest);
            case "toast" -> {
                String[] t = rest.split("\\s+");
                SpotifyRemote.Notice notice = SpotifyRemote.Notice.valueOf(t[0].toUpperCase(Locale.ROOT));
                long seconds = t.length > 1 ? Long.parseLong(t[1]) : 0;
                SpotifyHub.toast(notice, remote().playback().track(), seconds);
            }
            case "gamemusic" -> {
                var game = net.minecraft.client.Minecraft.getInstance().getMusicManager();
                org.apache.logging.log4j.LogManager.getLogger("Jello Spotify").info("spotify gamemusic: held={} game music={}",
                        com.mentalfrostbyte.jello.music.spotify.client.GameMusicGuard.holdGameMusic(), game.getCurrentMusicTranslationKey());
            }
            case "column" -> {
                SigmaScreenHost host = SigmaScreenHost.current();
                if (host != null && host.getRoot() instanceof NowPlayingScreen screen) {
                    screen.press(rest);
                }
            }
            default -> throw new IllegalArgumentException("spotify " + arg);
        }
    }

    private static DemoSpotifyApi api() {
        if (api == null) {
            throw new IllegalStateException("run \"spotify demo\" first");
        }
        return api;
    }

    private static SpotifyRemote remote() {
        return SpotifyHub.get();
    }
}
