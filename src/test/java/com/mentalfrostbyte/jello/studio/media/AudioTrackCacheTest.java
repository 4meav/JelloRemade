package com.mentalfrostbyte.jello.studio.media;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioTrackCacheTest {
    private final AtomicInteger decoded = new AtomicInteger();

    private AudioTrack of(String name) {
        return AudioTrack.of(Path.of("cache-test", name), path -> {
            this.decoded.incrementAndGet();
            return new AudioTrack();
        });
    }

    @Test
    void theSongInUseIsNeverLetGo() {
        AudioTrack playing = this.of("playing.mp3");
        for (int i = 0; i < 10; i++) {
            this.of("tried-" + i + ".mp3");
            assertSame(playing, this.of("playing.mp3"), "asked for every frame, so always the newest");
        }
        assertEquals(11, this.decoded.get());
    }

    @Test
    void keepsTheLastFewAndDecodesAgainAfterThat() {
        AudioTrack first = this.of("a.mp3");
        this.of("b.mp3");
        this.of("c.mp3");
        assertSame(first, this.of("a.mp3"), "switching back is free");
        this.of("d.mp3");
        this.of("e.mp3");
        this.of("f.mp3");
        assertFalse(AudioTrack.kept(Path.of("cache-test", "a.mp3")));
        assertTrue(AudioTrack.kept(Path.of("cache-test", "f.mp3")));
        int before = this.decoded.get();
        this.of("a.mp3");
        assertEquals(before + 1, this.decoded.get());
    }
}
