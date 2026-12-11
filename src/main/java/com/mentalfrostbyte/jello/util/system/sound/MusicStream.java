package com.mentalfrostbyte.jello.util.system.sound;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;

/**
 * A song being downloaded into memory by an {@link AudioStreamer} thread. Reads block until the requested bytes have
 * arrived, so playback can start while the rest downloads.
 * <p>
 * Port of upstream's class. Upstream busy-waited on volatile fields and read past the end of a partial buffer; this one
 * waits on a monitor, reports download errors to the reader, gives up when no data arrives for
 * {@link #STALL_TIMEOUT_MS}, and adds random access ({@link M4aDemuxer.Source}) for the demuxer and seeking. The
 * sequential {@code InputStream} methods are kept.
 */
public class MusicStream extends InputStream implements M4aDemuxer.Source {
    /** A read that waits this long without any new data fails. */
    public static final long STALL_TIMEOUT_MS = 45_000L;
    /** Downloads larger than this are refused (about 90 minutes of YouTube's 128 kbit/s audio). */
    public static final long MAX_SIZE = 96L << 20;

    private final AudioProcessor audioProcessor;
    private final Object lock = new Object();
    private MusicByteStream byteStream;
    private volatile int bufferEnd;
    private volatile int bufferPosition;
    private volatile boolean endOfStream;
    private volatile long contentLength = -1L;
    private volatile IOException failure;
    private volatile boolean closed;
    private final AudioStreamer streamer;
    private Thread streamingThread;

    /** Upstream's constructor: copies an already open stream (a local file, or a whole HTTP response). */
    public MusicStream(InputStream inputStream, AudioProcessor audioProcessor) {
        this.audioProcessor = audioProcessor;
        this.byteStream = new MusicByteStream(this);
        this.streamer = new AudioStreamer(this, inputStream);
        this.startStreaming();
    }

    /** Downloads the URL {@code urlSource} gives in HTTP Range chunks (see {@link AudioStreamer}). */
    public MusicStream(AudioStreamer.UrlSource urlSource, AudioProcessor audioProcessor) {
        this.audioProcessor = audioProcessor;
        this.byteStream = new MusicByteStream(this);
        this.streamer = new AudioStreamer(this, urlSource);
        this.startStreaming();
    }

    private void startStreaming() {
        this.streamingThread = new Thread(this.streamer, "Sigma Music download");
        this.streamingThread.setDaemon(true);
        this.streamingThread.start();
    }

    // ---- download side (AudioStreamer) ----

    void append(byte[] data, int offset, int length) throws IOException {
        if (this.closed) {
            throw new InterruptedIOException("Stream closed");
        }

        if ((long) this.bufferEnd + length > MAX_SIZE) {
            throw new IOException("Song is larger than " + (MAX_SIZE >> 20) + " MiB");
        }

        MusicByteStream bytes = this.byteStream;
        bytes.write(data, offset, length);
        synchronized (this.lock) {
            this.bufferEnd += length;
            this.lock.notifyAll();
        }
    }

    void setContentLength(long length) throws IOException {
        if (length > MAX_SIZE) {
            throw new IOException("Song is larger than " + (MAX_SIZE >> 20) + " MiB");
        }

        if (length > 0L && this.contentLength < 0L) {
            this.contentLength = length;
            this.byteStream.ensureCapacity((int) length);
        }
    }

    void finish() {
        synchronized (this.lock) {
            this.endOfStream = true;
            if (this.contentLength < 0L) {
                this.contentLength = this.bufferEnd;
            }

            this.lock.notifyAll();
        }

        MusicByteStream bytes = this.byteStream;
        if (this.audioProcessor != null && bytes != null) {
            synchronized (bytes) {
                this.audioProcessor.processBuffer(bytes.getBuffer(), 0, this.bufferEnd);
            }
        }
    }

    void fail(IOException exception) {
        synchronized (this.lock) {
            this.failure = exception;
            this.lock.notifyAll();
        }
    }

    public boolean isClosed() {
        return this.closed;
    }

    // ---- reading side ----

    public int getBufferEnd() {
        return this.bufferEnd;
    }

    public void setBufferEnd(int bufferEnd) {
        this.bufferEnd = bufferEnd;
    }

    public int getBufferPosition() {
        return this.bufferPosition;
    }

    public void setBufferPosition(int bufferPosition) {
        this.bufferPosition = bufferPosition;
    }

    public boolean isEndOfStream() {
        return this.endOfStream;
    }

    public AudioProcessor getAudioProcessor() {
        return this.audioProcessor;
    }

    public MusicByteStream getByteStream() {
        return this.byteStream;
    }

    @Override
    public long buffered() {
        return this.bufferEnd;
    }

    @Override
    public long length() {
        return this.contentLength;
    }

    @Override
    public int read(long position, byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }

        synchronized (this.lock) {
            long waitedSince = System.currentTimeMillis();
            int seenEnd = this.bufferEnd;
            while (this.bufferEnd <= position) {
                if (this.closed) {
                    throw new InterruptedIOException("Stream closed");
                }

                if (this.failure != null) {
                    throw new IOException("Download failed: " + this.failure.getMessage(), this.failure);
                }

                if (this.endOfStream) {
                    return -1;
                }

                if (this.bufferEnd != seenEnd) {
                    seenEnd = this.bufferEnd;
                    waitedSince = System.currentTimeMillis();
                } else if (System.currentTimeMillis() - waitedSince > STALL_TIMEOUT_MS) {
                    throw new IOException("No audio data for " + STALL_TIMEOUT_MS / 1000L + " s");
                }

                try {
                    this.lock.wait(250L);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Interrupted while waiting for audio data");
                }
            }

            int count = (int) Math.min(length, this.bufferEnd - position);
            MusicByteStream bytes = this.byteStream;
            synchronized (bytes) {
                System.arraycopy(bytes.getBuffer(), (int) position, buffer, offset, count);
            }

            return count;
        }
    }

    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }

        synchronized (this.lock) {
            this.closed = true;
            this.lock.notifyAll();
        }

        this.streamer.cancel();
        this.streamingThread.interrupt();
        this.bufferPosition = 0;
        super.close();
    }

    /** Waits (up to {@code timeoutMs}) for the download thread to end; true if it has. */
    public boolean awaitStreamer(long timeoutMs) throws InterruptedException {
        this.streamingThread.join(timeoutMs);
        return !this.streamingThread.isAlive();
    }

    @Override
    public int available() {
        return Math.max(0, this.bufferEnd - this.bufferPosition);
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        int count = this.read(one, 0, 1);
        return count < 0 ? -1 : one[0] & 0xFF;
    }

    @Override
    public int read(byte @NotNull [] data) throws IOException {
        return this.read(data, 0, data.length);
    }

    @Override
    public void reset() {
        this.bufferPosition = 0;
    }

    @Override
    public int read(byte @NotNull [] data, int offset, int length) throws IOException {
        int count = this.read(this.bufferPosition, data, offset, length);
        if (count > 0) {
            this.bufferPosition += count;
        }

        return count;
    }

    @Override
    public long skip(long bytes) {
        long skipped = Math.max(0L, bytes);
        this.bufferPosition += (int) skipped;
        return skipped;
    }
}
