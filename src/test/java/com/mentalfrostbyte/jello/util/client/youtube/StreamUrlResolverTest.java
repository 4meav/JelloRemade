package com.mentalfrostbyte.jello.util.client.youtube;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The stream URL cache: expiry, the disk file, batched prefetch and waiting on a lookup already running. */
class StreamUrlResolverTest {
    private static final long NOW = 1_765_400_000_000L;
    private static final String A = "aaaaaaaaaaa";
    private static final String B = "bbbbbbbbbbb";
    private static final String C = "ccccccccccc";

    private static URL url(String id, long expireSeconds) {
        try {
            return URI.create("https://rr1---sn-x.googlevideo.com/videoplayback?expire=" + expireSeconds + "&id=" + id).toURL();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void cachesUntilShortlyBeforeExpiry(@TempDir Path dir) throws Exception {
        AtomicLong clock = new AtomicLong(NOW);
        List<List<String>> calls = new CopyOnWriteArrayList<>();
        StreamUrlResolver resolver = new StreamUrlResolver((ids, onUrl, errors) -> {
            calls.add(List.copyOf(ids));
            for (String id : ids) {
                onUrl.accept(id, url(id, clock.get() / 1000L + 6 * 3600));
            }
        }, dir.resolve("urls.json"), clock::get);

        URL first = resolver.resolve(A);
        assertEquals(first, resolver.resolve(A));
        assertEquals(1, calls.size());

        // Valid until the expire= time minus the margin; then looked up again.
        clock.set(NOW + 6 * 3600_000L - StreamUrlResolver.EXPIRY_MARGIN_MS - 1000L);
        assertEquals(first, resolver.cached(A));
        clock.set(NOW + 6 * 3600_000L - StreamUrlResolver.EXPIRY_MARGIN_MS + 1000L);
        assertNull(resolver.cached(A));
        resolver.resolve(A);
        assertEquals(2, calls.size());

        // HTTP 403: forgotten.
        resolver.invalidate(A);
        assertNull(resolver.cached(A));
    }

    @Test
    void savesAndLoadsAcrossRestarts(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("music/urls.json");
        AtomicLong clock = new AtomicLong(NOW);
        StreamUrlResolver first = new StreamUrlResolver((ids, onUrl, errors) -> {
            onUrl.accept(A, url(A, NOW / 1000L + 3600));
            onUrl.accept(B, url(B, NOW / 1000L + 60)); // Expires within the margin: not worth keeping.
        }, file, clock::get);
        first.resolve(A);
        assertTrue(Files.isRegularFile(file));

        StreamUrlResolver second = new StreamUrlResolver((ids, onUrl, errors) -> {
            throw new AssertionError("looked up again: " + ids);
        }, file, clock::get);
        second.load();
        assertEquals(url(A, NOW / 1000L + 3600), second.resolve(A));
        assertNull(second.cached(B));

        // An hour later the saved URL is stale.
        StreamUrlResolver later = new StreamUrlResolver((ids, onUrl, errors) -> {
        }, file, () -> NOW + 3600_000L);
        later.load();
        assertNull(later.cached(A));

        // A broken file is ignored.
        Files.writeString(file, "{not json");
        StreamUrlResolver broken = new StreamUrlResolver((ids, onUrl, errors) -> {
        }, file, clock::get);
        broken.load();
        assertNull(broken.cached(A));
    }

    @Test
    void prefetchesInBatchesAndPlaybackWaitsForIt() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        List<List<String>> calls = new CopyOnWriteArrayList<>();
        StreamUrlResolver resolver = new StreamUrlResolver((ids, onUrl, errors) -> {
            calls.add(List.copyOf(ids));
            started.countDown();
            release.await();
            for (String id : ids) {
                if (id.equals(C)) {
                    errors.put(id, "Video unavailable. This video is not available in your country");
                } else {
                    onUrl.accept(id, url(id, NOW / 1000L + 3600));
                }
            }
        }, null, () -> NOW);

        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ids.add(String.format("%011d", i));
        }

        resolver.prefetch(ids);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        // The first song is in the first batch: a click on it waits for that lookup instead of starting yt-dlp.
        Thread click = new Thread(() -> {
            try {
                assertNotNull(resolver.resolve(ids.get(0)));
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        });
        click.start();
        Thread.sleep(200L);
        assertTrue(click.isAlive());
        release.countDown();
        click.join(5000L);
        resolver.shutdown(5000L);

        // 10 songs: batches of 4, 4 and 2 in up to 3 processes, nearest first, nothing looked up twice.
        assertEquals(3, calls.size());
        assertTrue(calls.stream().allMatch(batch -> batch.size() <= StreamUrlResolver.BATCH));
        assertEquals(ids, calls.stream().flatMap(List::stream).sorted().toList());
        assertTrue(calls.contains(List.of("00000000000", "00000000001", "00000000002", "00000000003")), calls.toString());
        for (String id : ids) {
            assertNotNull(resolver.cached(id));
        }
    }

    @Test
    void reportsYtDlpErrorsToTheWaitingClick() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        StreamUrlResolver resolver = new StreamUrlResolver((ids, onUrl, errors) -> {
            release.await();
            errors.put(C, "Video unavailable. The uploader has not made this video available in your country");
        }, null, () -> NOW);
        resolver.prefetch(List.of(C));
        while (!resolver.isResolving(C)) {
            Thread.sleep(5L);
        }

        release.countDown();
        YtDlp.YtDlpException failure = assertThrows(YtDlp.YtDlpException.class, () -> resolver.resolve(C));
        assertTrue(failure.reason().contains("not made this video available in your country"), failure.reason());
        resolver.shutdown(1000L);
    }
}
