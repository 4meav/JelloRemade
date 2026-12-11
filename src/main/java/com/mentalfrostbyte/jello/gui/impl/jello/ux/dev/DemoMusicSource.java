package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import org.newdawn.slick.opengl.Texture;

import java.util.ArrayList;
import java.util.List;

/**
 * TODO(release-remove): a fake player for the dev harness, so the music UI can be checked without network or the
 * music lane's branch. Its spectrum is synthetic.
 */
public final class DemoMusicSource implements NowPlayingSource {
    private final List<Track> queue = new ArrayList<>(List.of(
            new Track("Alan Walker - Fade", "", 264),
            new Track("Tobu - Candyland", "", 198),
            new Track("Elektronomia - Sky High", "", 238),
            new Track("Jim Yosef - Firefly", "", 254),
            new Track("Lost Sky - Dreams", "", 222)));
    private int index;
    private boolean playing = true;
    private double position = 74;
    private long last = SigmaClock.millis();
    private int volume = 64;
    private Repeat repeat = Repeat.ALL;
    private boolean shuffle;

    private void advance() {
        long now = SigmaClock.millis();
        if (this.playing) {
            this.position += (now - this.last) / 1000.0;
            if (this.position > this.duration()) {
                this.next();
            }
        }
        this.last = now;
    }

    @Override
    public boolean hasTrack() {
        return true;
    }

    @Override
    public boolean isPlaying() {
        return this.playing;
    }

    @Override
    public String rawTitle() {
        return this.queue.get(this.index).title();
    }

    @Override
    public double position() {
        this.advance();
        return this.position;
    }

    @Override
    public double duration() {
        return this.queue.get(this.index).durationSeconds();
    }

    @Override
    public Texture artwork() {
        return null;
    }

    @Override
    public boolean spectrum(float[] bands) {
        if (!this.playing) {
            return false;
        }
        double t = SigmaClock.millis() / 1000.0;
        for (int i = 0; i < bands.length; i++) {
            double beat = Math.pow(Math.max(0, Math.sin(t * Math.PI * 2 * 2.1)), 6);
            double v = 0.35 + 0.25 * Math.sin(t * (3.1 + i * 1.7) + i) + beat * (1.0 - (double) i / bands.length) * 0.5;
            bands[i] = (float) Math.max(0.05, Math.min(1, v));
        }
        return true;
    }

    @Override
    public void setPlaying(boolean playing) {
        this.advance();
        this.playing = playing;
    }

    @Override
    public void next() {
        this.index = (this.index + 1) % this.queue.size();
        this.position = 0;
    }

    @Override
    public void previous() {
        if (this.position > 3) {
            this.position = 0;
        } else {
            this.index = (this.index + this.queue.size() - 1) % this.queue.size();
            this.position = 0;
        }
    }

    @Override
    public void seek(double seconds) {
        this.position = Math.max(0, Math.min(this.duration(), seconds));
    }

    @Override
    public int volume() {
        return this.volume;
    }

    @Override
    public void setVolume(int volume) {
        this.volume = Math.max(0, Math.min(100, volume));
    }

    @Override
    public Repeat repeat() {
        return this.repeat;
    }

    @Override
    public void setRepeat(Repeat repeat) {
        this.repeat = repeat;
    }

    @Override
    public boolean shuffle() {
        return this.shuffle;
    }

    @Override
    public boolean supportsShuffle() {
        return true;
    }

    @Override
    public void setShuffle(boolean shuffle) {
        this.shuffle = shuffle;
    }

    @Override
    public List<Track> upNext(int max) {
        List<Track> next = new ArrayList<>();
        for (int i = 1; i <= Math.min(max, this.queue.size() - 1); i++) {
            next.add(this.queue.get((this.index + i) % this.queue.size()));
        }
        return next;
    }
}
