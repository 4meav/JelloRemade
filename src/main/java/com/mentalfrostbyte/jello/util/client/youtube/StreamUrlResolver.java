package com.mentalfrostbyte.jello.util.client.youtube;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/**
 * The audio stream URLs of songs: looked up with yt-dlp, kept until shortly before they expire (also on disk, so they
 * survive a restart), and looked up ahead of time for the songs the player shows.
 * <ul>
 *   <li>{@link #resolve} blocks until the URL is known. A lookup already running for the song, prefetch included, is
 *   waited on instead of started again.</li>
 *   <li>{@link #prefetch} queues songs (the first first); up to {@link #WORKERS} yt-dlp processes look them up,
 *   {@link #BATCH} songs per process, so one start of yt-dlp serves several songs.</li>
 * </ul>
 */
public final class StreamUrlResolver {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    /** A URL is looked up again this long before it expires. */
    public static final long EXPIRY_MARGIN_MS = 120_000L;
    static final int BATCH = 4;
    static final int WORKERS = 3;
    /** Entries kept on disk at most (those that expire last). */
    private static final int MAX_SAVED = 1000;

    /** One yt-dlp lookup of several songs ({@link YtDlp#audioStreamUrls}). */
    @FunctionalInterface
    public interface Lookup {
        void resolve(List<String> videoIds, BiConsumer<String, URL> onUrl, Map<String, String> errors) throws IOException, InterruptedException;
    }

    record Entry(URL url, long expiresAt) {
    }

    private final Lookup lookup;
    private final Path file;
    private final LongSupplier clock;
    private final Map<String, Entry> cache = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<URL>> resolving = new ConcurrentHashMap<>();
    /** Songs waiting for a prefetch worker; guarded by itself. */
    private final Deque<String> queue = new ArrayDeque<>();
    private final Set<Thread> workers = ConcurrentHashMap.newKeySet();
    private final Object saveLock = new Object();
    private volatile boolean dirty;
    private volatile boolean closed;

    /**
     * @param file where the URLs are kept between runs, or null
     */
    public StreamUrlResolver(Lookup lookup, Path file, LongSupplier clock) {
        this.lookup = lookup;
        this.file = file;
        this.clock = clock;
    }

    /** The cached URL of a song if it is still valid for at least {@link #EXPIRY_MARGIN_MS}, else null. */
    public URL cached(String videoId) {
        Entry entry = this.cache.get(videoId);
        if (entry == null) {
            return null;
        }

        if (entry.expiresAt - EXPIRY_MARGIN_MS > this.clock.getAsLong()) {
            return entry.url;
        }

        this.cache.remove(videoId, entry);
        return null;
    }

    /** Forgets a song's URL (the server refused it: HTTP 403). */
    public void invalidate(String videoId) {
        if (this.cache.remove(videoId) != null) {
            this.dirty = true;
        }
    }

    /** Whether a lookup of the song is running (a prefetch, or playback). */
    public boolean isResolving(String videoId) {
        return this.resolving.containsKey(videoId);
    }

    /**
     * The URL of a song: cached, from a lookup already running for it, or from a lookup of its own (blocking).
     *
     * @throws YtDlp.YtDlpException with yt-dlp's reason when it cannot play the song
     */
    public URL resolve(String videoId) throws IOException, InterruptedException {
        while (true) {
            URL cached = this.cached(videoId);
            if (cached != null) {
                return cached;
            }

            CompletableFuture<URL> mine = new CompletableFuture<>();
            CompletableFuture<URL> running = this.resolving.putIfAbsent(videoId, mine);
            if (running != null) {
                try {
                    return running.get();
                } catch (ExecutionException exception) {
                    if (exception.getCause() instanceof YtDlp.YtDlpException failed) {
                        throw failed;
                    }

                    continue; // That lookup was stopped or did not get to this song: look it up here.
                }
            }

            synchronized (this.queue) {
                this.queue.remove(videoId);
            }

            try {
                Map<String, String> errors = new LinkedHashMap<>();
                this.lookup.resolve(List.of(videoId), this::found, errors);
                URL url = this.cachedOrLatest(videoId);
                if (url == null) {
                    String reason = errors.get(videoId);
                    throw new YtDlp.YtDlpException("yt-dlp printed no URL for " + videoId, reason == null ? "" : "ERROR: " + reason);
                }

                mine.complete(url);
                return url;
            } catch (IOException | InterruptedException | RuntimeException exception) {
                mine.completeExceptionally(exception);
                throw exception;
            } finally {
                this.resolving.remove(videoId, mine);
                this.saveIfDirty();
            }
        }
    }

    /** The URL just found, even if yt-dlp gave one that expires within the margin (better than nothing). */
    private URL cachedOrLatest(String videoId) {
        Entry entry = this.cache.get(videoId);
        return entry == null ? null : entry.url;
    }

    /** A URL printed by yt-dlp: cache it and hand it to whoever waits for it. */
    private void found(String videoId, URL url) {
        this.cache.put(videoId, new Entry(url, YtDlp.expiryMillis(url, this.clock.getAsLong())));
        this.dirty = true;
        CompletableFuture<URL> waiting = this.resolving.get(videoId);
        if (waiting != null) {
            waiting.complete(url);
        }
    }

    /**
     * Looks up these songs in the background, in this order, before anything queued earlier (which is dropped: the
     * player shows other songs now). Songs already cached or being looked up are skipped.
     */
    public void prefetch(List<String> videoIds) {
        if (this.closed) {
            return;
        }

        synchronized (this.queue) {
            this.queue.clear();
            for (String id : videoIds) {
                if (YoutubeUtil.isVideoId(id) && !this.queue.contains(id) && this.cached(id) == null && !this.resolving.containsKey(id)) {
                    this.queue.addLast(id);
                }
            }

            this.startWorkers();
        }
    }

    /** Looks up one song next, ahead of the queue (the song that plays next). */
    public void prefetchFirst(String videoId) {
        if (this.closed || !YoutubeUtil.isVideoId(videoId) || this.cached(videoId) != null || this.resolving.containsKey(videoId)) {
            return;
        }

        synchronized (this.queue) {
            this.queue.remove(videoId);
            this.queue.addFirst(videoId);
            this.startWorkers();
        }
    }

    /** Under the queue lock: one worker per {@link #BATCH} songs waiting, at most {@link #WORKERS}. */
    private void startWorkers() {
        int wanted = Math.min(WORKERS, (this.queue.size() + BATCH - 1) / BATCH);
        while (this.workers.size() < wanted) {
            Thread thread = new Thread(this::work, "Sigma Music prefetch");
            thread.setDaemon(true);
            this.workers.add(thread);
            thread.start();
        }
    }

    private void work() {
        try {
            while (!this.closed) {
                Map<String, CompletableFuture<URL>> claimed = new LinkedHashMap<>();
                synchronized (this.queue) {
                    while (claimed.size() < BATCH && !this.queue.isEmpty()) {
                        String id = this.queue.pollFirst();
                        if (this.cached(id) != null) {
                            continue;
                        }

                        CompletableFuture<URL> future = new CompletableFuture<>();
                        if (this.resolving.putIfAbsent(id, future) == null) {
                            claimed.put(id, future);
                        }
                    }

                    if (claimed.isEmpty()) {
                        this.workers.remove(Thread.currentThread());
                        return;
                    }
                }

                this.lookUp(claimed);
            }
        } finally {
            this.workers.remove(Thread.currentThread());
        }
    }

    private void lookUp(Map<String, CompletableFuture<URL>> claimed) {
        Map<String, String> errors = new ConcurrentHashMap<>();
        long started = this.clock.getAsLong();
        try {
            this.lookup.resolve(new ArrayList<>(claimed.keySet()), this::found, errors);
            LOGGER.debug("Prefetched {} stream URL(s) in {} ms", claimed.size(), this.clock.getAsLong() - started);
        } catch (InterruptedException exception) {
            this.closed = true; // Client stopping.
        } catch (IOException | RuntimeException exception) {
            LOGGER.info("Could not prefetch {}: {}", claimed.keySet(), exception.toString());
        } finally {
            for (Map.Entry<String, CompletableFuture<URL>> entry : claimed.entrySet()) {
                String reason = errors.get(entry.getKey());
                // A yt-dlp error is final for whoever waits; anything else makes the waiter look the song up itself.
                entry.getValue().completeExceptionally(reason != null
                        ? new YtDlp.YtDlpException("yt-dlp could not resolve " + entry.getKey(), "ERROR: " + reason)
                        : new IOException("Not looked up: " + entry.getKey()));
                this.resolving.remove(entry.getKey(), entry.getValue());
            }

            this.saveIfDirty();
        }
    }

    /** Stops the prefetch workers (interrupting kills their yt-dlp) and waits for them briefly. Saves the cache. */
    public void shutdown(long joinMillis) {
        this.closed = true;
        synchronized (this.queue) {
            this.queue.clear();
        }

        for (Thread worker : this.workers) {
            worker.interrupt();
        }

        for (Thread worker : this.workers) {
            try {
                worker.join(joinMillis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        this.saveIfDirty();
    }

    /** Threads still running (dev harness). */
    public Set<Thread> workers() {
        return this.workers;
    }

    // ---- disk ----

    /** Reads the URLs saved by an earlier run; expired ones are dropped. A missing or broken file is ignored. */
    public void load() {
        if (this.file == null || !Files.isRegularFile(this.file)) {
            return;
        }

        try {
            JsonElement root = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8));
            JsonObject urls = root.isJsonObject() && root.getAsJsonObject().get("urls") instanceof JsonObject object ? object : new JsonObject();
            long now = this.clock.getAsLong();
            int loaded = 0;
            for (Map.Entry<String, JsonElement> entry : urls.entrySet()) {
                if (!YoutubeUtil.isVideoId(entry.getKey()) || !(entry.getValue() instanceof JsonObject value)) {
                    continue;
                }

                try {
                    URL url = URI.create(value.get("url").getAsString()).toURL();
                    long expires = value.get("expires").getAsLong();
                    if (url.getProtocol().equals("https") && expires - EXPIRY_MARGIN_MS > now) {
                        this.cache.putIfAbsent(entry.getKey(), new Entry(url, expires));
                        loaded++;
                    }
                } catch (RuntimeException | MalformedURLException ignored) {
                    // A broken entry.
                }
            }

            LOGGER.info("Loaded {} cached stream URL(s)", loaded);
        } catch (IOException | JsonParseException | IllegalStateException exception) {
            LOGGER.warn("Could not read {}: {}", this.file, exception.toString());
        }
    }

    private void saveIfDirty() {
        if (this.dirty) {
            this.save();
        }
    }

    /** Writes the valid URLs (atomically: a temporary file, then a move). */
    public void save() {
        if (this.file == null) {
            return;
        }

        synchronized (this.saveLock) {
            this.dirty = false;
            long now = this.clock.getAsLong();
            JsonObject urls = new JsonObject();
            this.cache.entrySet().stream()
                    .filter(entry -> entry.getValue().expiresAt - EXPIRY_MARGIN_MS > now)
                    .sorted(Comparator.comparingLong((Map.Entry<String, Entry> entry) -> entry.getValue().expiresAt).reversed())
                    .limit(MAX_SAVED)
                    .forEach(entry -> {
                        JsonObject value = new JsonObject();
                        value.addProperty("url", entry.getValue().url.toString());
                        value.addProperty("expires", entry.getValue().expiresAt);
                        urls.add(entry.getKey(), value);
                    });
            JsonObject root = new JsonObject();
            root.addProperty("version", 1);
            root.add("urls", urls);
            try {
                Files.createDirectories(this.file.getParent());
                Path temp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
                Files.writeString(temp, root.toString(), StandardCharsets.UTF_8);
                Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Could not save {}: {}", this.file, exception.toString());
            }
        }
    }
}
