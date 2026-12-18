package com.mentalfrostbyte.jello.visuals.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.screenshots.ShotLibrary;
import com.mentalfrostbyte.jello.screenshots.Screenshots;
import com.mentalfrostbyte.jello.screenshots.Uploader;
import com.mentalfrostbyte.jello.screenshots.ZeroXZeroHost;
import com.mojang.logging.LogUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The Screenshots self-test ({@code SIGMA_M5_TEST_MODE=shots}): takes F2 shots, checks the toast, opens the manager,
 * uploads one to a mock 0x0.st on 127.0.0.1 (never a real host: {@link Uploader} refuses non-local hosts while a
 * self-test runs), checks the saved link, removes it, and cleans up the files it made.
 */
final class ScreenshotsSelfTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ROOT);

    interface Then {
        void then(int delay, Consumer<Minecraft> action);
    }

    private static HttpServer server;
    private static final List<String> uploads = new CopyOnWriteArrayList<>();
    private static volatile int refusals;
    private static final List<String> deletes = new CopyOnWriteArrayList<>();
    private static final List<Path> made = new ArrayList<>();
    private static String clipboardBefore = "";
    private static String uploadedName = "";
    private static String refusedName = "";
    /** The mock answers the next upload with 403, as 0x0.st does when it blocks a client. */
    private static volatile boolean refuseNext;

    private ScreenshotsSelfTest() {
    }

    static void build(Then then, BiConsumer<Boolean, String> check, Consumer<String> shot) {
        then.then(0, mc -> {
            try {
                startMock();
            } catch (IOException e) {
                check.accept(false, "mock image host starts: " + e);
                return;
            }
            Uploader.use(new ZeroXZeroHost(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/")));
            check.accept(true, "mock image host on 127.0.0.1:" + server.getAddress().getPort());
            clipboardBefore = mc.keyboardHandler.getClipboard();
            ShotLibrary.setUploadsConfirmed(false);
            mc.player.setYRot(30);
            mc.player.setXRot(10);
        });
        // three F2 shots from different angles (the real F2 path, so the toast and the world line run)
        float[] yaws = {30, 150, 260};
        for (float yaw : yaws) {
            then.then(25, mc -> {
                mc.player.setYRot(yaw);
                mc.player.setXRot(yaw > 200 ? -20 : 15);
            });
            then.then(15, mc -> Screenshot.grab(mc, false));
        }
        then.then(20, mc -> {
            boolean toast = false;
            for (Notification n : Client.getInstance().notificationManager.getNotifications()) {
                toast |= Screenshots.toastTitle().equals(n.title) && Screenshots.toastActions().equals(n.desc);
            }
            check.accept(toast, "F2 shows the \"Screenshot saved\" toast with Copy · Upload · Open");
            shot.accept("21-toast");
            // Older days: copies named as yesterday's and last week's shots, so the grid has day groups.
            List<ShotLibrary.Shot> taken = ShotLibrary.refresh();
            check.accept(taken.size() >= 3, "three F2 shots in the screenshots folder (" + taken.size() + ")");
            for (ShotLibrary.Shot s : taken) {
                made.add(s.file());
            }
            if (!taken.isEmpty()) {
                String world = ShotLibrary.world(taken.get(0).name());
                check.accept(world != null && !world.isBlank(), "the newest shot remembers its world (" + world + ")");
            }
            LocalDateTime now = LocalDateTime.now();
            int i = 0;
            for (int days : new int[]{1, 1, 1, 1, 1, 6, 6}) {
                if (taken.isEmpty()) {
                    break;
                }
                LocalDateTime when = now.minusDays(days).withHour(20).withMinute(10 + i).withSecond(0);
                Path copy = ShotLibrary.folder().resolve(NAME.format(when) + ".png");
                try {
                    Files.copy(taken.get(i % taken.size()).file(), copy);
                    Files.setLastModifiedTime(copy, FileTime.from(when.atZone(ZoneId.systemDefault()).toInstant()));
                    made.add(copy);
                } catch (IOException e) {
                    LOGGER.warn("[M5 self-test] could not copy a shot", e);
                }
                i++;
            }
            ShotLibrary.setFavourite(ShotLibrary.refresh().get(1).name(), true);
            ScreenshotsScreen.openOn(taken.isEmpty() ? null : taken.get(0).name());
        });
        then.then(60, mc -> {
            ScreenshotsScreen screen = screen();
            check.accept(screen != null, "the Screenshots manager opens (\"Screenshots\" screen name)");
            check.accept(ShotLibrary.shots().size() >= 10, "manager lists " + ShotLibrary.shots().size() + " shots");
            shot.accept("22-manager");
            if (screen != null && !ScreenshotsScreen.picked().isEmpty()) {
                uploadedName = ScreenshotsScreen.picked().iterator().next();
                screen.press("upload");
            }
        });
        then.then(30, mc -> {
            check.accept(ScreenshotsScreen.asking() && uploads.isEmpty(), "the first upload asks once and uploads nothing yet");
            shot.accept("22b-confirm");
            ScreenshotsScreen screen = screen();
            if (screen != null) {
                screen.press("confirm:upload");
            }
        });
        then.then(60, mc -> {
            ShotLibrary.Upload upload = ShotLibrary.upload(uploadedName);
            check.accept(uploads.size() == 1, "one upload reached the mock host (" + uploads.size() + ")");
            check.accept(upload != null && upload.url().startsWith("http://127.0.0.1:") && !upload.deleteToken().isEmpty(),
                    "the upload is saved with its link and delete token: " + (upload == null ? "none" : upload.url()));
            check.accept(upload != null && upload.url().equals(mc.keyboardHandler.getClipboard()), "the link is on the clipboard");
            check.accept(Files.isRegularFile(ShotLibrary.store()), "uploads are saved in " + ShotLibrary.store());
            shot.accept("23-uploaded");
            // A refused upload: an error line, nothing saved, no retry.
            refuseNext = true;
            for (ShotLibrary.Shot s : ShotLibrary.shots()) {
                if (!s.name().equals(uploadedName) && refusedName.isEmpty()) {
                    refusedName = s.name();
                }
            }
            ScreenshotsScreen.pickForTest(List.of(refusedName));
            ScreenshotsScreen screen = screen();
            if (screen != null) {
                screen.press("upload");
            }
        });
        then.then(60, mc -> {
            Uploader.Status status = Uploader.status(refusedName);
            check.accept(!ScreenshotsScreen.asking(), "no second confirmation after the first");
            check.accept(status != null && status.state() == Uploader.State.FAILED && ShotLibrary.upload(refusedName) == null,
                    "a refused upload shows its error and keeps the shot local: " + (status == null ? "no status" : status.message()));
            check.accept(refusals == 1, "the refused upload was tried once, not retried (" + refusals + ")");
            shot.accept("23b-upload-refused");
        });
        then.then(10, mc -> {
            List<String> names = new ArrayList<>();
            for (ShotLibrary.Shot s : ShotLibrary.shots()) {
                if (names.size() < 3) {
                    names.add(s.name());
                }
            }
            ScreenshotsScreen.pickForTest(names);
        });
        then.then(40, mc -> {
            shot.accept("24-multi");
            ScreenshotsScreen.pickForTest(List.of(uploadedName));
            ScreenshotsScreen screen = screen();
            if (screen != null) {
                screen.press("link:remove");
            }
        });
        then.then(40, mc -> {
            check.accept(deletes.size() == 1, "Remove sent the delete token to the mock host (" + deletes.size() + ")");
            check.accept(ShotLibrary.upload(uploadedName) == null, "the removed upload is forgotten");
            ScreenshotsScreen screen = screen();
            if (screen != null) {
                screen.keyPressed(256);
            }
        });
        then.then(30, mc -> {
            check.accept(screen() == null, "Esc closes the manager");
            mc.keyboardHandler.setClipboard(clipboardBefore);
            // Clean up only what this test made (dev run folder), and its store entries.
            for (Path file : made) {
                try {
                    ShotLibrary.setFavourite(file.getFileName().toString(), false);
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    LOGGER.warn("[M5 self-test] could not remove {}", file, e);
                }
            }
            if (server != null) {
                server.stop(0);
            }
        });
    }

    private static ScreenshotsScreen screen() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null && host.getRoot() instanceof ScreenshotsScreen s ? s : null;
    }

    /** A stand-in for 0x0.st: POST / with a file answers a link and an X-Token; POST to the link with the token deletes. */
    private static void startMock() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                byte[] body = read(exchange.getRequestBody());
                String path = exchange.getRequestURI().getPath();
                if (!"POST".equals(exchange.getRequestMethod())) {
                    reply(exchange, 405, "");
                } else if ("/".equals(path) && refuseNext) {
                    refuseNext = false;
                    refusals++;
                    reply(exchange, 403, "Your client is blocked.");
                } else if ("/".equals(path)) {
                    String text = new String(body, StandardCharsets.ISO_8859_1);
                    if (!text.contains("name=\"file\"") || !text.contains("\u0089PNG")) {
                        reply(exchange, 400, "no file");
                        return;
                    }
                    String id = UUID.randomUUID().toString().substring(0, 8);
                    uploads.add(id);
                    exchange.getResponseHeaders().add("X-Token", "token-" + id);
                    reply(exchange, 200, "http://127.0.0.1:" + server.getAddress().getPort() + "/s/" + id + ".png\n");
                } else if (path.startsWith("/s/")) {
                    String id = path.substring(3).replace(".png", "");
                    String form = new String(body, StandardCharsets.UTF_8);
                    if (form.contains("token=token-" + id) && form.contains("delete=")) {
                        deletes.add(id);
                        reply(exchange, 200, "");
                    } else {
                        reply(exchange, 401, "bad token");
                    }
                } else {
                    reply(exchange, 404, "");
                }
            }
        });
        server.start();
    }

    private static byte[] read(InputStream in) throws IOException {
        return in.readAllBytes();
    }

    private static void reply(HttpExchange exchange, int code, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }
}
