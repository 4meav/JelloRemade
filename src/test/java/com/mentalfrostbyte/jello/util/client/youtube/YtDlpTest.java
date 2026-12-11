package com.mentalfrostbyte.jello.util.client.youtube;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
        assertThrows(IllegalArgumentException.class, () -> YtDlp.audioStreamUrl("--exec=x"));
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
    void picksReleaseAsset() {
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
