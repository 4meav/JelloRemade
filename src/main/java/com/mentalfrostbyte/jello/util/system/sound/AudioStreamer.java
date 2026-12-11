package com.mentalfrostbyte.jello.util.system.sound;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The download thread of a {@link MusicStream}.
 * <p>
 * Port of upstream's class, which copied one long HTTP response. googlevideo.com throttles a single response to about
 * playback speed, so the URL is now fetched in HTTP {@code Range} requests of {@link #CHUNK_SIZE} bytes, which are
 * served at full speed. A 403 or 410 means the signed URL expired: {@link UrlSource#refresh()} gets a new one (yt-dlp)
 * and the download continues where it stopped. Other errors are retried {@link #MAX_RETRIES} times.
 */
public final class AudioStreamer implements Runnable {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    /** Bytes per Range request after the first. */
    public static final int CHUNK_SIZE = 4 << 20;
    /** Bytes of the first Range request: small, so the header and the first seconds of audio arrive at once. */
    public static final int FIRST_CHUNK_SIZE = 256 << 10;
    static final int MAX_RETRIES = 3;
    static final int MAX_URL_REFRESHES = 2;
    private static final int TIMEOUT_MS = 15_000;
    private static final Pattern CONTENT_RANGE = Pattern.compile("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)");

    /** Where the stream URL comes from. Both methods may block (yt-dlp runs) and run on the download thread. */
    public interface UrlSource {
        URL get() throws IOException;

        /** A fresh URL after the old one was refused (HTTP 403/410). */
        URL refresh() throws IOException;
    }

    private final InputStream inputStream;
    private final UrlSource urlSource;
    public final MusicStream musicStream;
    private volatile URLConnection connection;
    private volatile InputStream body;
    /** Bytes of the file appended to the stream so far (Range mode). */
    private long position;

    public AudioStreamer(MusicStream musicStream, InputStream inputStream) {
        this.musicStream = musicStream;
        this.inputStream = inputStream;
        this.urlSource = null;
    }

    public AudioStreamer(MusicStream musicStream, UrlSource urlSource) {
        this.musicStream = musicStream;
        this.inputStream = null;
        this.urlSource = urlSource;
    }

    @Override
    public void run() {
        try {
            if (this.inputStream != null) {
                this.copy(this.inputStream);
            } else {
                this.download();
            }

            if (!this.musicStream.isClosed()) {
                this.musicStream.finish();
            }
        } catch (IOException exception) {
            if (!this.musicStream.isClosed() && !(exception instanceof InterruptedIOException)) {
                LOGGER.warn("Song download failed: {}", exception.toString());
            }

            this.musicStream.fail(exception);
        } finally {
            this.closeQuietly();
        }
    }

    /** Called from {@link MusicStream#close()} on another thread: aborts a blocked connect or read. */
    void cancel() {
        this.closeQuietly();
    }

    private void closeQuietly() {
        InputStream in = this.body;
        if (in != null) {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }

        if (this.inputStream != null) {
            try {
                this.inputStream.close();
            } catch (IOException ignored) {
            }
        }

        if (this.connection instanceof HttpURLConnection http) {
            http.disconnect();
        }
    }

    private void copy(InputStream in) throws IOException {
        byte[] buffer = new byte[16384];
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (this.musicStream.isClosed() || Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("Stream closed");
            }

            if (read > 0) {
                this.musicStream.append(buffer, 0, read);
            }
        }
    }

    private void download() throws IOException {
        URL url = this.urlSource.get();
        long total = -1L;
        int failures = 0;
        int refreshes = 0;
        while (total < 0L || this.position < total) {
            if (this.musicStream.isClosed() || Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("Stream closed");
            }

            long position = this.position;
            long end = position + (position == 0L ? FIRST_CHUNK_SIZE : CHUNK_SIZE) - 1L;
            if (total > 0L) {
                end = Math.min(end, total - 1L);
            }

            try {
                HttpURLConnection http = (HttpURLConnection) url.openConnection();
                this.connection = http;
                http.setConnectTimeout(TIMEOUT_MS);
                http.setReadTimeout(TIMEOUT_MS);
                http.setInstanceFollowRedirects(true);
                http.setUseCaches(false);
                http.setRequestProperty("Range", "bytes=" + position + "-" + end);
                int code = http.getResponseCode();
                if (code == 403 || code == 410) {
                    http.disconnect();
                    if (++refreshes > MAX_URL_REFRESHES) {
                        throw new IOException("HTTP " + code + " after " + MAX_URL_REFRESHES + " URL refreshes");
                    }

                    LOGGER.info("Stream URL refused (HTTP {}), resolving it again", code);
                    url = this.urlSource.refresh();
                    continue;
                }

                if (code == 416 && total < 0L && position > 0L) {
                    break; // Past the end of a file whose size was never reported.
                }

                long skip = 0L;
                if (code == 206) {
                    String range = http.getHeaderField("Content-Range");
                    Matcher matcher = range == null ? null : CONTENT_RANGE.matcher(range);
                    if (matcher == null || !matcher.find() || Long.parseLong(matcher.group(1)) != position) {
                        throw new IOException("Unexpected Content-Range: " + range);
                    }

                    if (!matcher.group(3).equals("*")) {
                        total = Long.parseLong(matcher.group(3));
                        this.musicStream.setContentLength(total);
                    }
                } else if (code == 200) {
                    // The server ignored the Range header: the body is the whole file.
                    total = http.getContentLengthLong();
                    this.musicStream.setContentLength(total);
                    skip = position;
                } else {
                    throw new IOException("HTTP " + code);
                }

                long received = this.readBody(http, skip);
                if (code == 200) {
                    total = this.position;
                }

                if (received > 0L) {
                    failures = 0;
                } else if (total < 0L) {
                    break;
                }
            } catch (InterruptedIOException exception) {
                throw exception;
            } catch (IOException exception) {
                if (this.musicStream.isClosed() || ++failures > MAX_RETRIES) {
                    throw exception;
                }

                LOGGER.info("Song download error at byte {} ({}), retry {}/{}", this.position, exception.toString(), failures, MAX_RETRIES);
                try {
                    Thread.sleep(500L * failures);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Interrupted");
                }
            } finally {
                this.closeQuietly();
                this.connection = null;
                this.body = null;
            }
        }
    }

    /** Copies the response body into the stream, skipping its first {@code skip} bytes; returns the bytes kept. */
    private long readBody(HttpURLConnection http, long skip) throws IOException {
        long kept = 0L;
        try (InputStream in = http.getInputStream()) {
            this.body = in;
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (this.musicStream.isClosed()) {
                    throw new InterruptedIOException("Stream closed");
                }

                int offset = 0;
                if (skip > 0L) {
                    int skipped = (int) Math.min(skip, read);
                    skip -= skipped;
                    offset = skipped;
                }

                if (read > offset) {
                    this.musicStream.append(buffer, offset, read - offset);
                    this.position += read - offset;
                    kept += read - offset;
                }
            }
        }

        return kept;
    }
}
