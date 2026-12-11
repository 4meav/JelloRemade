package com.mentalfrostbyte.jello.util.client.youtube;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** yt-dlp output parsing, argument cleaning, executable lookup and the installer's asset and checksum choice. */
class YtDlpTest {
    @Test
    void parsesFlatPlaylist() throws IOException {
        String json = "[youtube:tab] Downloading webpage\n{\"id\": \"PLx\", \"_type\": \"playlist\", \"entries\": ["
                + "{\"_type\": \"url\", \"id\": \"K4DyBUG242c\", \"title\": \"Cartoon - On & On (feat. Daniel Levi) [NCS Release]\", \"duration\": 208.0},"
                + "{\"id\": \"aaaaaaaaaaa\", \"title\": \"[Private video]\"},"
                + "{\"id\": \"bbbbbbbbbbb\", \"title\": \"[Deleted video]\"},"
                + "{\"id\": \"ccccccccccc\", \"title\": \"Members\", \"availability\": \"subscriber_only\"},"
                + "{\"id\": \"not-an-id\", \"title\": \"Bad id\"},"
                + "{\"id\": \"K4DyBUG242c\", \"title\": \"Duplicate\"},"
                + "{\"id\": \"dddddddddd_\", \"title\": \"Caf\\u00e9 \\ud83c\\udfb5\"},"
                + "\"junk\", null]}";
        List<YoutubeJPGThumbnail> videos = YtDlp.parseFlatPlaylist(json);
        assertEquals(2, videos.size());
        assertEquals("K4DyBUG242c", videos.get(0).videoID);
        assertEquals("Cartoon - On & On (feat. Daniel Levi) [NCS Release]", videos.get(0).title);
        assertEquals("https://i.ytimg.com/vi/K4DyBUG242c/mqdefault.jpg", videos.get(0).fullUrl);
        assertEquals("Café 🎵", videos.get(1).title);

        assertEquals(0, YtDlp.parseFlatPlaylist("{\"id\": \"x\", \"title\": \"empty\"}").size());
        assertThrows(YtDlp.YtDlpException.class, () -> YtDlp.parseFlatPlaylist("ERROR: nothing"));
        assertThrows(YtDlp.YtDlpException.class, () -> YtDlp.parseFlatPlaylist("{\"entries\": [}"));
    }

    @Test
    void cleansSearchQueries() {
        assertEquals("NCS on on", YtDlp.cleanQuery("  NCS\t on  on ", true));
        assertEquals("a b c d e", YtDlp.cleanQuery("a&b|c%d^e", true));
        assertEquals("rock n roll", YtDlp.cleanQuery("rock \"n\" roll!", true));
        assertEquals("Beyoncé - Halo, live: 2009", YtDlp.cleanQuery("Beyoncé - Halo, live: 2009", true));
        assertEquals("a&b \"c\"", YtDlp.cleanQuery("a&b \"c\"\n", false));
        assertEquals("", YtDlp.cleanQuery(null, false));
        assertEquals(100, YtDlp.cleanQuery("x".repeat(300), false).length());
    }

    @Test
    void readsUrlExpiry() throws Exception {
        URL url = URI.create("https://rr1---sn-abc.googlevideo.com/videoplayback?expire=1765432100&ei=x&itag=140").toURL();
        assertEquals(1765432100_000L, YtDlp.expiryMillis(url, 0L));
        URL last = URI.create("https://example.com/a?x=1&expire=1765432100").toURL();
        assertEquals(1765432100_000L, YtDlp.expiryMillis(last, 0L));
        URL none = URI.create("https://example.com/a?notexpire=1").toURL();
        assertEquals(5000L + 3_600_000L, YtDlp.expiryMillis(none, 5000L));
    }

    @Test
    void validatesIds() {
        assertEquals(true, YoutubeUtil.isVideoId("K4DyBUG242c"));
        assertEquals(false, YoutubeUtil.isVideoId("K4DyBUG242"));
        assertEquals(false, YoutubeUtil.isVideoId("K4DyBUG242c&list=x"));
        assertEquals(false, YoutubeUtil.isVideoId(null));
        assertThrows(IllegalArgumentException.class, () -> YtDlp.playlist("PL&calc"));
        assertThrows(IllegalArgumentException.class, () -> YtDlp.channel("a b"));
        assertThrows(IllegalArgumentException.class, () -> YtDlp.audioStreamUrls(List.of("K4DyBUG242c", "--exec=x"), (id, url) -> {
        }, new HashMap<>()));
    }

    @Test
    void findsExecutableOnPath(@TempDir Path dir) throws IOException {
        Path empty = Files.createDirectory(dir.resolve("empty"));
        Path shims = Files.createDirectory(dir.resolve("shims"));
        Path both = Files.createDirectory(dir.resolve("both"));
        Files.createFile(shims.resolve("yt-dlp.bat"));
        Files.createFile(both.resolve("yt-dlp.bat"));
        Files.createFile(both.resolve("yt-dlp.exe"));
        String path = String.join(File.pathSeparator, "", empty.toString(), "\"" + shims + "\"", both.toString());

        // Windows: the first directory that has one wins, and an .exe beats a .bat in the same directory.
        assertEquals(shims.resolve("yt-dlp.bat").toAbsolutePath(), YtDlp.findOnPath(path, ".COM;.EXE;.BAT;.CMD", true));
        assertEquals(both.resolve("yt-dlp.exe").toAbsolutePath(), YtDlp.findOnPath(both.toString(), ".BAT;.EXE", true));
        assertNull(YtDlp.findOnPath(empty.toString(), null, true));
        assertNull(YtDlp.findOnPath(null, null, true));
        assertNull(YtDlp.findOnPath(shims.toString(), ".JS;.VBS", true));
    }

    @Test
    void resolvesPyenvShimToPython(@TempDir Path dir) throws IOException {
        Path root = dir.resolve("pyenv-win");
        Path shim = Files.createDirectories(root.resolve("shims")).resolve("yt-dlp.bat");
        Files.createFile(shim);
        Path withModule = Files.createDirectories(root.resolve("versions/3.10.9/Lib/site-packages/yt_dlp"));
        Files.createFile(withModule.resolve("__init__.py"));
        Path python = Files.createFile(root.resolve("versions/3.10.9/python.exe"));
        Path scriptOnly = Files.createDirectories(root.resolve("versions/3.12.4/Scripts"));
        Path script = Files.createFile(scriptOnly.resolve("yt-dlp.exe"));
        Files.createFile(root.resolve("versions/3.12.4/python.exe"));
        Files.writeString(root.resolve("version"), "3.10.9\n");
        Path work = Files.createDirectories(dir.resolve("game"));

        // The global version: python -I -m yt_dlp, no cmd.exe.
        YtDlp.Launcher global = YtDlp.resolveLauncher(shim, null, work);
        assertEquals(List.of(python.toString(), "-I", "-X", "utf8", "-m", "yt_dlp"), global.command());
        assertFalse(global.isShim());
        // PYENV_VERSION wins; the first listed version that has yt-dlp is used, its Scripts exe if not a module.
        assertEquals(List.of(script.toString()), YtDlp.resolveLauncher(shim, "9.9.9 3.12.4", work).command());
        // A .python-version file in the working directory (or above) comes before the global version.
        Files.writeString(dir.resolve(".python-version"), "3.12.4");
        assertEquals(List.of(script.toString()), YtDlp.resolveLauncher(shim, "", work).command());
        // No version with yt-dlp: the shim itself (slow, but it works).
        YtDlp.Launcher fallback = YtDlp.resolveLauncher(shim, "9.9.9", work);
        assertEquals(List.of(shim.toString()), fallback.command());
        assertTrue(fallback.isShim());
        // A real executable runs as is; a .bat that is not a pyenv shim too.
        Path exe = Files.createFile(dir.resolve("yt-dlp.exe"));
        assertEquals(List.of(exe.toString()), YtDlp.resolveLauncher(exe, null, work).command());
        Path otherBat = Files.createFile(work.resolve("yt-dlp.cmd"));
        assertEquals(List.of(otherBat.toString()), YtDlp.resolveLauncher(otherBat, null, work).command());
    }

    @Test
    void pairsPrintedIdsAndUrls() {
        Map<String, URL> found = new LinkedHashMap<>();
        YtDlp.UrlLineParser parser = new YtDlp.UrlLineParser(new LinkedHashSet<>(List.of("K4DyBUG242c", "DArzZ3RvejU", "LLuShq1I19w")), found::put);
        parser.accept("Deprecated Feature: Support for Python version 3.10 has been deprecated.");
        parser.accept("K4DyBUG242c");
        parser.accept("https://rr4---sn-x.googlevideo.com/videoplayback?expire=1765432100&itag=140");
        parser.accept("DArzZ3RvejU");
        parser.accept("LLuShq1I19w\r");
        parser.accept("https://rr8---sn-x.googlevideo.com/videoplayback?expire=1765432200");
        parser.accept("https://stray.example/no-id-before");
        assertEquals(List.of("K4DyBUG242c", "LLuShq1I19w"), List.copyOf(found.keySet()));
        assertEquals("https://rr8---sn-x.googlevideo.com/videoplayback?expire=1765432200", found.get("LLuShq1I19w").toString());
    }

    @Test
    void unpacksOnedirBuild(@TempDir Path dir) throws IOException {
        Path zip = dir.resolve("yt-dlp_win.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (String name : List.of("_internal/", "_internal/python312.dll", "_internal/yt-dlp-helper.exe", "yt-dlp.exe")) {
                out.putNextEntry(new ZipEntry(name));
                if (!name.endsWith("/")) {
                    out.write(name.getBytes(StandardCharsets.UTF_8));
                }
                out.closeEntry();
            }
        }

        Path into = dir.resolve("onedir");
        assertEquals(into.resolve("yt-dlp.exe").toAbsolutePath().normalize(), YtDlpInstaller.unzip(zip, into));
        assertTrue(Files.isRegularFile(into.resolve("_internal/python312.dll")));

        Path evil = dir.resolve("evil.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(evil))) {
            out.putNextEntry(new ZipEntry("../outside.exe"));
            out.closeEntry();
        }

        assertThrows(IOException.class, () -> YtDlpInstaller.unzip(evil, dir.resolve("evil")));
        assertFalse(Files.exists(dir.resolve("outside.exe")));
    }

    @Test
    void picksReleaseAsset() {
        assertEquals("yt-dlp_win.zip", YtDlpInstaller.onedirAssetName("Windows 11", "amd64"));
        assertEquals("yt-dlp_win_arm64.zip", YtDlpInstaller.onedirAssetName("Windows 11", "aarch64"));
        assertEquals("yt-dlp_win_x86.zip", YtDlpInstaller.onedirAssetName("Windows 10", "x86"));
        assertNull(YtDlpInstaller.onedirAssetName("Linux", "amd64"));
        assertEquals("yt-dlp.exe", YtDlpInstaller.assetName("Windows 11", "amd64"));
        assertEquals("yt-dlp_arm64.exe", YtDlpInstaller.assetName("Windows 11", "aarch64"));
        assertEquals("yt-dlp_x86.exe", YtDlpInstaller.assetName("Windows 10", "x86"));
        assertEquals("yt-dlp_macos", YtDlpInstaller.assetName("Mac OS X", "aarch64"));
        assertEquals("yt-dlp_linux", YtDlpInstaller.assetName("Linux", "amd64"));
        assertEquals("yt-dlp_linux_aarch64", YtDlpInstaller.assetName("Linux", "aarch64"));
    }

    @Test
    void readsChecksumFile() {
        String a = "a".repeat(64);
        String b = "B".repeat(64);
        String sums = a + "  yt-dlp\n" + b + " *yt-dlp.exe\r\n" + "c".repeat(64) + "  yt-dlp.exe.sig\nnot a line\n";
        assertEquals(a, YtDlpInstaller.expectedHash(sums, "yt-dlp"));
        assertEquals("b".repeat(64), YtDlpInstaller.expectedHash(sums, "yt-dlp.exe"));
        assertNull(YtDlpInstaller.expectedHash(sums, "yt-dlp_macos"));
        assertNull(YtDlpInstaller.expectedHash("short  yt-dlp.exe", "yt-dlp.exe"));
    }
}
