package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.util.client.youtube.YoutubeVideoData;
import com.mentalfrostbyte.jello.util.system.sound.AudioRepeatMode;
import org.newdawn.slick.opengl.Texture;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link NowPlayingSource} over lane MU's Jello {@link MusicManager}: title, play state, position, length, seek, volume,
 * repeat, previous/next, the video thumbnail as artwork and the spectrum frames. Up Next needs read access to the
 * queue, which MusicManager keeps private: see {@code docs/ux-patches/04-MU-musicmanager-queue-getters.patch}. The
 * player has no shuffle mode, so the button is hidden.
 */
public class MusicManagerSource implements NowPlayingSource {
    /** Spectrum normaliser: follows the loudest band down slowly so bars use their full height. */
    private double peak = 1.0E-3;

    private static MusicManager music() {
        Client client = Client.getInstance();
        return client == null ? null : client.musicManager;
    }

    @Override
    public boolean hasTrack() {
        MusicManager m = music();
        return m != null && m.getSongTitle() != null && !m.getSongTitle().isEmpty();
    }

    @Override
    public boolean isPlaying() {
        MusicManager m = music();
        return m != null && m.isPlayingSong() && this.hasTrack();
    }

    @Override
    public String rawTitle() {
        MusicManager m = music();
        return m == null || m.getSongTitle() == null ? "" : m.getSongTitle();
    }

    @Override
    public double position() {
        MusicManager m = music();
        return m == null || !this.hasTrack() ? -1 : m.getDuration();
    }

    @Override
    public double duration() {
        MusicManager m = music();
        return m == null || !this.hasTrack() ? -1 : m.getDurationInt();
    }

    @Override
    public Texture artwork() {
        MusicManager m = music();
        // The square crop. getSongThumbnail() is the blurred 1.16 background strip, which looked smeared as artwork.
        return m == null || !this.hasTrack() ? null : m.getNotificationImage();
    }

    @Override
    public boolean spectrum(float[] bands) {
        MusicManager m = music();
        if (m == null || !this.isPlaying() || m.visualizerData.isEmpty()) {
            return false;
        }
        double[] frame;
        try {
            frame = m.visualizerData.get(0);
        } catch (IndexOutOfBoundsException e) {
            return false;
        }
        if (frame == null || frame.length == 0) {
            return false;
        }
        // log-spaced bands over the frame's bins
        int n = bands.length;
        double max = 0;
        double[] raw = new double[n];
        for (int b = 0; b < n; b++) {
            int lo = (int) Math.floor(Math.pow(frame.length, (double) b / n));
            int hi = Math.max(lo + 1, (int) Math.floor(Math.pow(frame.length, (double) (b + 1) / n)));
            double sum = 0;
            for (int i = Math.max(0, lo - 1); i < Math.min(frame.length, hi); i++) {
                sum = Math.max(sum, Math.abs(frame[i]));
            }
            raw[b] = Math.sqrt(sum);
            max = Math.max(max, raw[b]);
        }
        this.peak = Math.max(max, this.peak * 0.995);
        for (int b = 0; b < n; b++) {
            bands[b] = (float) Math.min(1.0, raw[b] / Math.max(1.0E-6, this.peak));
        }
        return true;
    }

    @Override
    public void setPlaying(boolean playing) {
        MusicManager m = music();
        if (m != null) {
            m.setPlaying(playing);
        }
    }

    @Override
    public void next() {
        MusicManager m = music();
        try {
            if (m != null) {
                m.playNextSong();
            }
        } catch (UnsupportedOperationException ignored) {
            // main's stub
        }
    }

    @Override
    public void previous() {
        MusicManager m = music();
        try {
            if (m != null) {
                m.playPreviousSong();
            }
        } catch (UnsupportedOperationException ignored) {
            // main's stub
        }
    }

    @Override
    public void seek(double seconds) {
        MusicManager m = music();
        try {
            if (m != null) {
                m.setDuration(seconds);
            }
        } catch (UnsupportedOperationException ignored) {
            // main's stub
        }
    }

    @Override
    public int volume() {
        MusicManager m = music();
        return m == null ? 0 : m.getVolume();
    }

    @Override
    public void setVolume(int volume) {
        MusicManager m = music();
        if (m != null) {
            m.setVolume(volume);
        }
    }

    @Override
    public Repeat repeat() {
        MusicManager m = music();
        if (m == null) {
            return Repeat.OFF;
        }
        return switch (m.getRepeat()) {
            case NO_REPEAT -> Repeat.OFF;
            case REPEAT -> Repeat.ALL;
            case LOOP_CURRENT -> Repeat.ONE;
        };
    }

    @Override
    public void setRepeat(Repeat repeat) {
        MusicManager m = music();
        if (m != null) {
            m.setRepeat(switch (repeat) {
                case OFF -> AudioRepeatMode.NO_REPEAT;
                case ALL -> AudioRepeatMode.REPEAT;
                case ONE -> AudioRepeatMode.LOOP_CURRENT;
            });
        }
    }

    @Override
    public boolean shuffle() {
        return false;
    }

    @Override
    public void setShuffle(boolean shuffle) {
    }

    @Override
    public List<Track> upNext(int max) {
        MusicManager m = music();
        if (m == null || !this.hasTrack()) {
            return List.of();
        }
        List<YoutubeVideoData> queue = m.getQueue();
        int index = m.getQueueIndex();
        List<Track> next = new ArrayList<>();
        boolean wrap = m.getRepeat() == AudioRepeatMode.REPEAT;
        for (int i = 1; i < queue.size() && next.size() < max; i++) {
            int at = index + i;
            if (at >= queue.size()) {
                if (!wrap) {
                    break;
                }
                at -= queue.size();
            }
            YoutubeVideoData video = queue.get(at);
            next.add(new Track(video.title == null ? "" : video.title, "", -1));
        }
        return next;
    }

    @Override
    public void playUpNext(int index) {
        MusicManager m = music();
        if (m != null) {
            int size = m.getQueue().size();
            if (size > 0) {
                m.playQueueIndex((m.getQueueIndex() + 1 + index) % size);
            }
        }
    }
}
