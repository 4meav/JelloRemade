package com.mentalfrostbyte.jello.util.system.sound;

import java.io.ByteArrayOutputStream;

/**
 * The in-memory copy of the song a {@link MusicStream} serves. Ported; the port adds a capacity constructor so a
 * download of known size is not copied while it grows. Writers and readers of {@link #getBuffer()} synchronize on this
 * object (the {@code ByteArrayOutputStream} methods already do).
 */
public final class MusicByteStream extends ByteArrayOutputStream {
    public final MusicStream musicStream;

    public MusicByteStream(MusicStream musicStream) {
        this.musicStream = musicStream;
    }

    public MusicByteStream(MusicStream musicStream, int capacity) {
        super(capacity);
        this.musicStream = musicStream;
    }

    /** The backing array; replaced when the stream grows, so read it while holding this object's monitor. */
    public byte[] getBuffer() {
        return this.buf;
    }

    /** Grows the backing array to at least {@code capacity} bytes, once the download size is known. */
    public synchronized void ensureCapacity(int capacity) {
        if (capacity > this.buf.length) {
            this.buf = java.util.Arrays.copyOf(this.buf, capacity);
        }
    }
}
