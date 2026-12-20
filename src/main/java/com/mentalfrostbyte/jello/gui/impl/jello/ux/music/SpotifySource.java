package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyArt;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link NowPlayingSource} over {@link SpotifyRemote}: what Spotify plays, from the latest poll, with the progress
 * running on between polls. Commands go to the remote's thread; nothing here waits. This source never has a spectrum:
 * Jello's Spotify connection gives no audio, and what it does give may not be analysed or timed to visuals. (The music
 * bars' "Computer sound" setting is separate: it follows whatever the computer plays and knows nothing of this source.)
 * The art is drawn by Spotify's rules ({@link #strictArt()}).
 */
public class SpotifySource implements NowPlayingSource {
    private static @Nullable SpotifyRemote remote() {
        return SpotifyHub.active();
    }

    /** The latest playback (empty when Spotify may not run). */
    public Playback playback() {
        SpotifyRemote r = remote();
        return r == null ? Playback.EMPTY : r.playback();
    }

    /** The HUD drew this source (the pill): keeps the HUD poll going. */
    public void seen() {
        SpotifyRemote r = remote();
        if (r != null) {
            r.seen(SpotifyRemote.Surface.HUD);
        }
    }

    /** True when the last answer is old (offline or waiting out a limit): surfaces grey it out. */
    public boolean stale() {
        SpotifyRemote r = remote();
        return r != null && r.stale();
    }

    /** The device's name when Spotify plays somewhere other than this computer, else null. */
    public @Nullable String otherDevice() {
        Device d = this.playback().device();
        return d == null || thisComputer(d) ? null : d.name();
    }

    private static volatile String hostName;

    /**
     * True for this computer's own Spotify app: a "Computer" device named like this computer (Spotify names its desktop
     * app after the computer). Another computer of the player's is not "This PC".
     */
    public static boolean thisComputer(@Nullable Device d) {
        if (d == null || !d.computer()) {
            return false;
        }
        String host = hostName;
        if (host == null) {
            String env = System.getenv("COMPUTERNAME");
            if (env == null || env.isEmpty()) {
                try {
                    env = java.net.InetAddress.getLocalHost().getHostName();
                } catch (java.io.IOException | RuntimeException e) {
                    env = "";
                }
            }
            host = env;
            hostName = host;
        }
        String name = d.name();
        return name.equalsIgnoreCase(host) || name.equalsIgnoreCase("This PC") || !host.isEmpty() && name.toLowerCase(java.util.Locale.ROOT)
                .startsWith(host.toLowerCase(java.util.Locale.ROOT));
    }

    /** What the device chip and the pill call a device: "This PC" for this computer, else its own name. */
    public static String deviceLabel(Device d) {
        return thisComputer(d) ? JelloText.t("spotify.device.thisPc", "This PC") : d.name();
    }

    /**
     * The status pill's two lines (board 14): "Paused · Title" while paused, and the artist line with "on Living Room
     * Speaker" when another device plays and "view only" without Premium.
     */
    public String[] pillLines() {
        Playback p = this.playback();
        String title = this.title();
        String artist = this.artist();
        if (p.hasTrack() && !p.playing()) {
            title = JelloText.t("spotify.pill.paused", "Paused · {0}", title);
        }
        String device = this.otherDevice();
        if (device != null) {
            artist = JelloText.t("spotify.pill.on", "{0} · on {1}", artist, device);
        }
        SpotifyRemote r = remote();
        if (r != null && r.viewOnly()) {
            artist = JelloText.t("spotify.pill.viewOnly", "{0} · view only", artist);
        }
        return new String[]{title, artist};
    }

    @Override
    public String id() {
        return MusicSources.SPOTIFY;
    }

    @Override
    public String displayName() {
        return "Spotify";
    }

    @Override
    public boolean hasTrack() {
        return this.playback().hasTrack();
    }

    @Override
    public boolean isPlaying() {
        Playback p = this.playback();
        return p.hasTrack() && p.playing();
    }

    @Override
    public boolean showInPill() {
        return this.hasTrack() && SpotifyHub.showInHud() && !SpotifyHub.offCamera();
    }

    @Override
    public String rawTitle() {
        Playback p = this.playback();
        if (!p.hasTrack()) {
            return "";
        }
        String artist = p.track().artistLine();
        return artist.isEmpty() ? p.track().name() : artist + " - " + p.track().name();
    }

    @Override
    public String title() {
        Playback p = this.playback();
        return p.hasTrack() ? p.track().name() : "";
    }

    @Override
    public String artist() {
        Playback p = this.playback();
        return p.hasTrack() ? p.track().artistLine() : "";
    }

    @Override
    public double position() {
        Playback p = this.playback();
        return p.hasTrack() ? p.progressAt(System.currentTimeMillis()) / 1000.0 : -1;
    }

    @Override
    public double duration() {
        Playback p = this.playback();
        return p.hasTrack() && p.track().durationMs() > 0 ? p.track().durationMs() / 1000.0 : -1;
    }

    @Override
    public @Nullable Texture artwork() {
        Playback p = this.playback();
        return p.hasTrack() ? SpotifyArt.texture(p.track().artUrl(300)) : null;
    }

    /** The small art (rows, pill). */
    public @Nullable Texture smallArtwork() {
        Playback p = this.playback();
        return p.hasTrack() ? SpotifyArt.texture(p.track().artUrl(64)) : null;
    }

    /** Colours from the art for backdrops, or null. */
    public int @Nullable [] palette() {
        Playback p = this.playback();
        return p.hasTrack() ? SpotifyArt.palette(p.track().artUrl(300)) : null;
    }

    @Override
    public boolean spectrum(float[] bands) {
        return false;
    }

    @Override
    public void setPlaying(boolean playing) {
        SpotifyRemote r = remote();
        if (r != null) {
            r.setPlaying(playing);
        }
    }

    @Override
    public void next() {
        SpotifyRemote r = remote();
        if (r != null && !this.playback().disallows().next()) {
            r.next();
        }
    }

    @Override
    public void previous() {
        SpotifyRemote r = remote();
        if (r != null && !this.playback().disallows().previous()) {
            r.previous();
        }
    }

    @Override
    public void seek(double seconds) {
        SpotifyRemote r = remote();
        if (r != null && this.canSeek()) {
            r.seek(Math.round(Math.max(0, seconds) * 1000));
        }
    }

    @Override
    public int volume() {
        Device d = this.playback().device();
        return d == null ? 0 : d.volumePercent();
    }

    @Override
    public void setVolume(int volume) {
        SpotifyRemote r = remote();
        if (r != null && this.canSetVolume()) {
            r.setVolume(volume);
        }
    }

    @Override
    public Repeat repeat() {
        return switch (this.playback().repeat()) {
            case OFF -> Repeat.OFF;
            case CONTEXT -> Repeat.ALL;
            case TRACK -> Repeat.ONE;
        };
    }

    @Override
    public void setRepeat(Repeat repeat) {
        SpotifyRemote r = remote();
        if (r != null) {
            r.setRepeat(switch (repeat) {
                case OFF -> SpotifyModels.Repeat.OFF;
                case ALL -> SpotifyModels.Repeat.CONTEXT;
                case ONE -> SpotifyModels.Repeat.TRACK;
            });
        }
    }

    @Override
    public boolean shuffle() {
        return this.playback().shuffle();
    }

    @Override
    public boolean supportsShuffle() {
        return true;
    }

    @Override
    public void setShuffle(boolean shuffle) {
        SpotifyRemote r = remote();
        if (r != null) {
            r.setShuffle(shuffle);
        }
    }

    @Override
    public List<Track> upNext(int max) {
        SpotifyRemote r = remote();
        if (r == null) {
            return List.of();
        }
        r.seen(SpotifyRemote.Surface.UP_NEXT);
        List<Track> out = new ArrayList<>();
        for (SpotifyModels.Track t : r.queue().next()) {
            if (out.size() >= max) {
                break;
            }
            out.add(new Track(t.name(), t.artistLine(), t.durationMs() / 1000.0));
        }
        return out;
    }

    /** The queue's songs as Spotify gives them (art, URIs), at most {@code max}. */
    public List<SpotifyModels.Track> upNextTracks(int max) {
        SpotifyRemote r = remote();
        if (r == null) {
            return List.of();
        }
        List<SpotifyModels.Track> next = r.queue().next();
        return next.size() <= max ? next : next.subList(0, max);
    }

    /**
     * Plays the {@code index}-th song of Up Next: within the playlist or album playing, else on its own. (Spotify has
     * no "skip to queue position" call.)
     */
    @Override
    public void playUpNext(int index) {
        SpotifyRemote r = remote();
        List<SpotifyModels.Track> next = this.upNextTracks(index + 1);
        if (r == null || index >= next.size()) {
            return;
        }
        String uri = next.get(index).uri();
        Playback p = this.playback();
        String type = p.contextType() == null ? "" : p.contextType();
        if (p.contextUri() != null && !p.contextUri().isEmpty() && (type.equals("playlist") || type.equals("album"))) {
            r.playContext(p.contextUri(), uri);
        } else {
            // Liked Songs, an artist or no context: Spotify takes no offset there, so play the rest of Up Next as a list
            List<String> uris = new ArrayList<>();
            for (SpotifyModels.Track t : this.upNextTracks(50).subList(index, Math.min(50, this.upNextTracks(50).size()))) {
                uris.add(t.uri());
            }
            r.playTracks(uris);
        }
    }

    @Override
    public boolean canControl() {
        SpotifyRemote r = remote();
        return r != null && r.canControl() && !r.stale();
    }

    @Override
    public boolean canSeek() {
        return this.canControl() && this.duration() > 0 && !this.playback().disallows().seek();
    }

    @Override
    public boolean canSetVolume() {
        Device d = this.playback().device();
        return this.canControl() && d != null && d.supportsVolume();
    }

    @Override
    public boolean strictArt() {
        return true;
    }
}
