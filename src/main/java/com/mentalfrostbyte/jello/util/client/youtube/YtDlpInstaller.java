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
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads the official yt-dlp release for this OS from GitHub ({@code github.com/yt-dlp/yt-dlp}) and checks it
 * against that release's {@code SHA2-256SUMS} before using it. On Windows the onedir build ({@code yt-dlp_win.zip},
 * unpacked into {@link YtDlp#managedOnedir()}) is preferred: the single-file {@code yt-dlp.exe} unpacks itself to a
 * temporary directory on every start, which costs seconds per song. Elsewhere, or if the release has no onedir
 * build, the single file goes to {@link YtDlp#managedExecutable()}.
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
    /** In the onedir directory: the executable's path relative to it, written last (marks a complete install). */
    static final String ONEDIR_MARKER = ".sigma-exe";
    private static final int MAX_ZIP_ENTRIES = 20_000;

    private YtDlpInstaller() {
    }

    /** The single-file release asset for an OS ({@code os.name}) and CPU ({@code os.arch}). */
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

    /** The onedir release asset for an OS and CPU (Windows only), or null. */
    static String onedirAssetName(String osName, String arch) {
        String os = osName.toLowerCase(Locale.ROOT);
        String cpu = arch.toLowerCase(Locale.ROOT);
        if (!os.startsWith("windows")) {
            return null;
        }

        return cpu.equals("aarch64") || cpu.equals("arm64") ? "yt-dlp_win_arm64.zip"
                : cpu.equals("x86") || cpu.equals("i386") || cpu.equals("i686") ? "yt-dlp_win_x86.zip" : "yt-dlp_win.zip";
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
     * Downloads, verifies and installs yt-dlp: the onedir build where the release has one, else the single file.
     *
     * @return the installed executable
     */
    /** The latest yt-dlp release's tag (e.g. {@code 2026.11.30}), from GitHub's /latest redirect. */
    public static String latestTag() throws IOException, InterruptedException {
        return latestTag(HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build());
    }

    private static String latestTag(HttpClient noRedirects) throws IOException, InterruptedException {
        HttpResponse<Void> latest = noRedirects.send(request(RELEASES + "/latest"), HttpResponse.BodyHandlers.discarding());
        String location = latest.headers().firstValue("location").orElse("");
        Matcher matcher = TAG.matcher(location);
        if (latest.statusCode() / 100 != 3 || !matcher.matches()) {
            throw new IOException("Could not find the latest yt-dlp release (HTTP " + latest.statusCode() + ")");
        }
        return matcher.group(1);
    }

    public static Path install() throws IOException, InterruptedException {
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        HttpClient noRedirects = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
        HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build();

        // 1. The latest release's tag (GitHub redirects /latest to /tag/<tag>).
        String tag = latestTag(noRedirects);
        String base = RELEASES + "/download/" + tag + "/";

        // 2. That release's checksums.
        HttpResponse<byte[]> sumsResponse = client.send(request(base + "SHA2-256SUMS"), HttpResponse.BodyHandlers.ofByteArray());
        if (sumsResponse.statusCode() != 200 || sumsResponse.body().length > 1 << 16) {
            throw new IOException("Could not download SHA2-256SUMS (HTTP " + sumsResponse.statusCode() + ")");
        }

        String sums = new String(sumsResponse.body(), StandardCharsets.UTF_8);

        // 3. The onedir build (Windows), unpacked and swapped in.
        String onedir = onedirAssetName(os, arch);
        String onedirHash = onedir == null ? null : expectedHash(sums, onedir);
        if (onedirHash != null) {
            return installOnedir(client, base + onedir, onedir, onedirHash, tag);
        }

        // 3. Else the single file.
        String asset = assetName(os, arch);
        String expected = expectedHash(sums, asset);
        if (expected == null) {
            throw new IOException("SHA2-256SUMS does not list " + asset);
        }

        Path target = YtDlp.managedExecutable();
        LOGGER.info("Downloading yt-dlp {} ({})", tag, asset);
        Path part = download(client, base + asset, asset, expected, target.resolveSibling(target.getFileName() + ".part"));
        if (!YtDlp.isWindows() && !part.toFile().setExecutable(true, true)) {
            Files.deleteIfExists(part);
            throw new IOException("Could not make " + target + " executable");
        }

        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        LOGGER.info("Installed yt-dlp {} at {}", tag, target);
        return target;
    }

    /** Downloads the verified zip, unpacks it next to the target and swaps it in; the marker file is written last. */
    private static Path installOnedir(HttpClient client, String url, String asset, String expected, String tag)
            throws IOException, InterruptedException {
        Path dir = YtDlp.managedOnedir();
        LOGGER.info("Downloading yt-dlp {} ({})", tag, asset);
        Path zip = download(client, url, asset, expected, dir.resolveSibling(asset + ".part"));
        Path staging = dir.resolveSibling(dir.getFileName() + ".new");
        try {
            deleteTree(staging);
            Path exe = unzip(zip, staging);
            String relative = staging.relativize(exe).toString().replace('\\', '/');
            deleteTree(dir);
            Files.move(staging, dir, StandardCopyOption.ATOMIC_MOVE);
            Files.writeString(dir.resolve(ONEDIR_MARKER), relative, StandardCharsets.UTF_8);
            Path installed = dir.resolve(relative);
            LOGGER.info("Installed yt-dlp {} at {}", tag, installed);
            return installed;
        } finally {
            Files.deleteIfExists(zip);
            deleteTree(staging);
        }
    }

    /** Unpacks {@code zip} into {@code into} (no entry may leave it) and returns the shallowest {@code yt-dlp*.exe}. */
    static Path unzip(Path zip, Path into) throws IOException {
        Path root = into.toAbsolutePath().normalize();
        Files.createDirectories(root);
        Path exe = null;
        long total = 0L;
        int entries = 0;
        byte[] buffer = new byte[65536];
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (++entries > MAX_ZIP_ENTRIES) {
                    throw new IOException("Too many files in the yt-dlp archive");
                }

                Path out = root.resolve(entry.getName()).normalize();
                if (!out.startsWith(root) || out.equals(root)) {
                    throw new IOException("Bad path in the yt-dlp archive: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                    continue;
                }

                Files.createDirectories(out.getParent());
                try (OutputStream file = Files.newOutputStream(out)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        total += read;
                        if (total > MAX_SIZE) {
                            throw new IOException("The yt-dlp archive unpacks to more than " + (MAX_SIZE >> 20) + " MiB");
                        }

                        file.write(buffer, 0, read);
                    }
                }

                String name = out.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.startsWith("yt-dlp") && name.endsWith(".exe")
                        && (exe == null || root.relativize(out).getNameCount() < root.relativize(exe).getNameCount())) {
                    exe = out;
                }
            }
        }

        if (exe == null) {
            throw new IOException("The yt-dlp archive has no yt-dlp executable");
        }

        return exe;
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }

        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    /** Streams {@code url} to {@code part}, hashing it on the way; deletes it unless its SHA-256 is {@code expected}. */
    private static Path download(HttpClient client, String url, String asset, String expected, Path part)
            throws IOException, InterruptedException {
        Files.createDirectories(part.getParent());
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException(exception);
        }

        HttpResponse<InputStream> response = client.send(request(url), HttpResponse.BodyHandlers.ofInputStream());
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

        String actual = HexFormat.of().formatHex(digest.digest());
        if (!actual.equals(expected)) {
            Files.deleteIfExists(part);
            throw new IOException("Checksum mismatch for " + asset + ": expected " + expected + ", got " + actual);
        }

        LOGGER.info("{} verified (SHA-256 {})", asset, actual);
        return part;
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", "Sigma-Jello-Music").GET().build();
    }
}
