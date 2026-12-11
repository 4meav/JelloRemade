package com.mentalfrostbyte.jello.util.client.youtube;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads the official yt-dlp release for this OS from GitHub ({@code github.com/yt-dlp/yt-dlp}) into
 * {@link YtDlp#managedExecutable()}, and checks it against that release's {@code SHA2-256SUMS} before using it.
 * <p>
 * Runs only when the player presses "Download" on the music player's dependency alert (upstream downloaded yt-dlp at
 * every startup without a check). The release tag is resolved first, so the checksum file and the executable always
 * come from the same release. Blocking: call off the render thread.
 */
public final class YtDlpInstaller {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    private static final String RELEASES = "https://github.com/yt-dlp/yt-dlp/releases";
    private static final Pattern TAG = Pattern.compile("^(?:https://github\\.com)?/yt-dlp/yt-dlp/releases/tag/([0-9A-Za-z._-]{1,40})$");
    private static final long MAX_SIZE = 256L << 20;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private YtDlpInstaller() {
    }

    /** The release asset for an OS ({@code os.name}) and CPU ({@code os.arch}). */
    static String assetName(String osName, String arch) {
        String os = osName.toLowerCase(Locale.ROOT);
        String cpu = arch.toLowerCase(Locale.ROOT);
        boolean arm64 = cpu.equals("aarch64") || cpu.equals("arm64");
        if (os.startsWith("windows")) {
            return arm64 ? "yt-dlp_arm64.exe" : cpu.equals("x86") || cpu.equals("i386") || cpu.equals("i686") ? "yt-dlp_x86.exe" : "yt-dlp.exe";
        } else if (os.contains("mac") || os.contains("darwin")) {
            return "yt-dlp_macos";
        } else if (arm64) {
            return "yt-dlp_linux_aarch64";
        } else if (cpu.startsWith("arm")) {
            return "yt-dlp_linux_armv7l";
        } else {
            return "yt-dlp_linux";
        }
    }

    /** The SHA-256 that {@code sums} (a {@code SHA2-256SUMS} file) lists for {@code asset}, or null. */
    static String expectedHash(String sums, String asset) {
        for (String line : sums.split("\\R")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length == 2 && parts[0].matches("[0-9a-fA-F]{64}")) {
                String name = parts[1].startsWith("*") ? parts[1].substring(1) : parts[1];
                if (name.equals(asset)) {
                    return parts[0].toLowerCase(Locale.ROOT);
                }
            }
        }

        return null;
    }

    /**
     * Downloads, verifies and installs yt-dlp at {@link YtDlp#managedExecutable()}.
     *
     * @return the installed executable
     */
    public static Path install() throws IOException, InterruptedException {
        Path target = YtDlp.managedExecutable();
        String asset = assetName(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
        HttpClient noRedirects = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
        HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build();

        // 1. The latest release's tag (GitHub redirects /latest to /tag/<tag>).
        HttpResponse<Void> latest = noRedirects.send(request(RELEASES + "/latest"), HttpResponse.BodyHandlers.discarding());
        String location = latest.headers().firstValue("location").orElse("");
        Matcher matcher = TAG.matcher(location);
        if (latest.statusCode() / 100 != 3 || !matcher.matches()) {
            throw new IOException("Could not find the latest yt-dlp release (HTTP " + latest.statusCode() + ")");
        }

        String base = RELEASES + "/download/" + matcher.group(1) + "/";
        LOGGER.info("Downloading yt-dlp {} ({})", matcher.group(1), asset);

        // 2. That release's checksums.
        HttpResponse<byte[]> sumsResponse = client.send(request(base + "SHA2-256SUMS"), HttpResponse.BodyHandlers.ofByteArray());
        if (sumsResponse.statusCode() != 200 || sumsResponse.body().length > 1 << 16) {
            throw new IOException("Could not download SHA2-256SUMS (HTTP " + sumsResponse.statusCode() + ")");
        }

        String expected = expectedHash(new String(sumsResponse.body(), StandardCharsets.UTF_8), asset);
        if (expected == null) {
            throw new IOException("SHA2-256SUMS does not list " + asset);
        }

        // 3. The executable, hashed while it is written next to the target.
        Files.createDirectories(target.getParent());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException(exception);
        }

        HttpResponse<InputStream> response = client.send(request(base + asset), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(part)) {
            if (response.statusCode() != 200) {
                throw new IOException("Could not download " + asset + " (HTTP " + response.statusCode() + ")");
            }

            byte[] buffer = new byte[65536];
            long total = 0L;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_SIZE) {
                    throw new IOException(asset + " is larger than " + (MAX_SIZE >> 20) + " MiB");
                }

                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }

                digest.update(buffer, 0, read);
                out.write(buffer, 0, read);
            }
        } catch (IOException | InterruptedException | RuntimeException exception) {
            Files.deleteIfExists(part);
            throw exception;
        }

        // 4. Verify, then move into place.
        String actual = HexFormat.of().formatHex(digest.digest());
        if (!actual.equals(expected)) {
            Files.deleteIfExists(part);
            throw new IOException("Checksum mismatch for " + asset + ": expected " + expected + ", got " + actual);
        }

        if (!YtDlp.isWindows() && !part.toFile().setExecutable(true, true)) {
            Files.deleteIfExists(part);
            throw new IOException("Could not make " + target + " executable");
        }

        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        LOGGER.info("Installed yt-dlp {} at {} (SHA-256 {})", matcher.group(1), target, actual);
        return target;
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", "Sigma-Jello-Music").GET().build();
    }
}
