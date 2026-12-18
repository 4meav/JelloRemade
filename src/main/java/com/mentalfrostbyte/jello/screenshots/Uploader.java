package com.mentalfrostbyte.jello.screenshots;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.visuals.dev.VisualsSelfTest;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Uploads and removals, one at a time on a background thread. Hosts are pluggable ({@link ImageHost}); new uploads go
 * to the current one, a removal to the host its upload names. Results land in {@link ShotLibrary} and reach the
 * caller on the render thread. Nothing is uploaded unless the user asks (the Upload button, the toast, the Spotlight).
 * <p>
 * Dev self-tests point the host at a local mock server; while a self-test runs, any host that is not on this machine
 * is refused, so a test can never upload a real screenshot.
 */
public final class Uploader {
    public enum State {UPLOADING, REMOVING, FAILED}

    public record Status(State state, String message) {
    }

    private static final Map<String, ImageHost> hosts = new LinkedHashMap<>();
    private static final Map<String, Status> statuses = new ConcurrentHashMap<>();
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello screenshot uploads");
        thread.setDaemon(true);
        return thread;
    });
    private static ImageHost current;

    static {
        register(new ZeroXZeroHost(ZeroXZeroHost.DEFAULT_BASE));
        current = hosts.get(ZeroXZeroHost.ID);
    }

    private Uploader() {
    }

    public static void register(ImageHost host) {
        hosts.put(host.id(), host);
    }

    /** Makes {@code host} (registered or not) the one new uploads go to. */
    public static void use(ImageHost host) {
        register(host);
        current = host;
    }

    public static ImageHost host() {
        return current;
    }

    public static @Nullable Status status(String name) {
        return statuses.get(name);
    }

    public static boolean busy(String name) {
        Status status = statuses.get(name);
        return status != null && status.state() != State.FAILED;
    }

    public static void clearFailure(String name) {
        statuses.computeIfPresent(name, (k, v) -> v.state() == State.FAILED ? null : v);
    }

    /** Uploads {@code shot}; {@code done} gets the upload, or null when it failed (the status says why). */
    public static void upload(ShotLibrary.Shot shot, @Nullable Consumer<ShotLibrary.@Nullable Upload> done) {
        String name = shot.name();
        if (busy(name)) {
            return;
        }
        ImageHost host = current;
        statuses.put(name, new Status(State.UPLOADING, JelloText.t("screenshots.uploader.uploading", "Uploading…")));
        worker.execute(() -> {
            ShotLibrary.Upload upload = null;
            String error = null;
            try {
                guard(host);
                long bytes = Files.size(shot.file());
                if (bytes > host.maxBytes()) {
                    throw new IOException(JelloText.t("screenshots.uploader.tooBig", "Too big for {0}", host.displayName()));
                }
                upload = host.upload(shot.file());
            } catch (IOException e) {
                error = e.getMessage() == null ? JelloText.t("screenshots.uploader.failed", "Upload failed") : e.getMessage();
                Client.logger.warn("Screenshot upload failed: {}", error);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                error = JelloText.t("screenshots.uploader.cancelled", "Upload cancelled");
            } catch (RuntimeException e) {
                error = JelloText.t("screenshots.uploader.failed", "Upload failed");
                Client.logger.warn("Screenshot upload failed", e);
            }
            ShotLibrary.Upload result = upload;
            String failure = error;
            Minecraft.getInstance().execute(() -> {
                if (result != null) {
                    statuses.remove(name);
                    ShotLibrary.setUpload(name, result);
                } else {
                    statuses.put(name, new Status(State.FAILED, failure));
                }
                if (done != null) {
                    done.accept(result);
                }
            });
        });
    }

    /** Takes {@code name}'s upload down with its delete token, then forgets it; {@code done} gets success. */
    public static void remove(String name, @Nullable Consumer<Boolean> done) {
        ShotLibrary.Upload upload = ShotLibrary.upload(name);
        if (upload == null || busy(name)) {
            return;
        }
        ImageHost host = hosts.getOrDefault(upload.host(), current);
        statuses.put(name, new Status(State.REMOVING, JelloText.t("screenshots.uploader.removing", "Removing…")));
        worker.execute(() -> {
            String error = null;
            try {
                guard(host);
                if (VisualsSelfTest.ENABLED && !loopback(URI.create(upload.url()))) {
                    throw new IOException("Self-test: refusing a non-local upload link");
                }
                host.delete(upload);
            } catch (IOException e) {
                error = e.getMessage() == null ? JelloText.t("screenshots.uploader.removeFailed", "Remove failed") : e.getMessage();
                Client.logger.warn("Removing an upload failed: {}", error);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                error = JelloText.t("screenshots.uploader.removeCancelled", "Remove cancelled");
            } catch (RuntimeException e) {
                error = JelloText.t("screenshots.uploader.removeFailed", "Remove failed");
                Client.logger.warn("Removing an upload failed", e);
            }
            String failure = error;
            Minecraft.getInstance().execute(() -> {
                if (failure == null) {
                    statuses.remove(name);
                    ShotLibrary.setUpload(name, null);
                } else {
                    statuses.put(name, new Status(State.FAILED, failure));
                }
                if (done != null) {
                    done.accept(failure == null);
                }
            });
        });
    }

    /** While a dev self-test runs, only a host on this machine (the mock server) may be contacted. */
    private static void guard(ImageHost host) throws IOException {
        if (!VisualsSelfTest.ENABLED) {
            return;
        }
        URI base = host instanceof ZeroXZeroHost zero ? zero.base() : null;
        if (base == null || !loopback(base)) {
            throw new IOException("Self-test: refusing a non-local image host");
        }
    }

    private static boolean loopback(URI uri) throws IOException {
        return uri.getHost() != null && InetAddress.getByName(uri.getHost()).isLoopbackAddress();
    }
}
