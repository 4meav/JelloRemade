package com.mentalfrostbyte.jello.util.client.youtube;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The music player's YouTube backend: runs the yt-dlp executable.
 * <ul>
 *   <li>Lists: {@code yt-dlp --flat-playlist -J} on a playlist id, a channel's videos page or {@code ytsearchN:}.</li>
 *   <li>Stream URLs: {@code yt-dlp -f "bestaudio[ext=m4a]" -g}.</li>
 * </ul>
 * Replaces upstream's HTML scraping of YouTube/Google ({@code ThumbnailUtil}) and the youtube-dl wrapper library.
 * The executable is looked up on {@code PATH} first, then at {@code sigma5/music/yt-dlp(.exe)} (where
 * {@link YtDlpInstaller} puts it). Every call blocks, so callers run it off the render thread; each has a timeout and
 * kills the process tree when it expires or the calling thread is interrupted.
 */
public final class YtDlp {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    /** Videos listed per playlist or channel (upstream scraped the first page, about 100). */
    public static final int LIST_LIMIT = 100;
    /** Search results (upstream asked Google for 21). */
    public static final int SEARCH_RESULTS = 21;
    public static final Duration LIST_TIMEOUT = Duration.ofSeconds(120);
    public static final Duration URL_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_OUTPUT = 32 << 20;
    private static final Pattern LIST_ID = Pattern.compile("[A-Za-z0-9_-]{2,64}");
    private static final Pattern HANDLE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern EXPIRE = Pattern.compile("[?&]expire=(\\d{9,11})(?:&|$)");
    private static final List<String> BASE_ARGS = List.of("--ignore-config", "--no-warnings", "--socket-timeout", "15");

    /**
     * Dev harness only (TODO(release-remove) with {@code MusicTestHarness}): treat yt-dlp as missing, to show the
     * dependency alert without uninstalling it.
     */
    public static volatile boolean pretendMissing;

    private YtDlp() {
    }

    /** yt-dlp failed: a non-zero exit, a timeout or output that could not be read. */
    public static final class YtDlpException extends IOException {
        public final String errorOutput;

        public YtDlpException(String message, String errorOutput) {
            super(message);
            this.errorOutput = errorOutput == null ? "" : errorOutput;
        }

        /** yt-dlp's last {@code ERROR:} line, or the message. */
        public String reason() {
            String reason = this.getMessage();
            for (String line : this.errorOutput.split("\\R")) {
                if (line.startsWith("ERROR:")) {
                    reason = line.substring(6).trim();
                }
            }

            return reason;
        }
    }

    // ---- locating ----

    /** Whether a yt-dlp executable was found. */
    public static boolean isAvailable() {
        return locate() != null;
    }

    /** The yt-dlp to run: the first one on {@code PATH}, else {@link #managedExecutable()}, else null. */
    public static Path locate() {
        if (pretendMissing) {
            return null;
        }

        boolean windows = isWindows();
        Path onPath = findOnPath(System.getenv("PATH"), System.getenv("PATHEXT"), windows);
        if (onPath != null) {
            return onPath;
        }

        Path managed = managedExecutable();
        return Files.isRegularFile(managed) ? managed : null;
    }

    /** Where the in-game download puts yt-dlp: {@code sigma5/music/yt-dlp} ({@code yt-dlp.exe} on Windows). */
    public static Path managedExecutable() {
        File dir = Client.getInstance().file;
        return dir.toPath().resolve("music").resolve(isWindows() ? "yt-dlp.exe" : "yt-dlp").toAbsolutePath();
    }

    /**
     * Searches {@code pathEnv} for {@code yt-dlp}. On Windows the extensions of {@code pathExt} are tried in order
     * (an {@code .exe} before a {@code .bat}/{@code .cmd} shim in the same directory); elsewhere the file must be
     * executable.
     */
    static Path findOnPath(String pathEnv, String pathExt, boolean windows) {
        if (pathEnv == null || pathEnv.isBlank()) {
            return null;
        }

        List<String> extensions = new ArrayList<>();
        if (windows) {
            String exts = pathExt == null || pathExt.isBlank() ? ".COM;.EXE;.BAT;.CMD" : pathExt;
            for (String ext : exts.split(";")) {
                String lower = ext.trim().toLowerCase(Locale.ROOT);
                if (lower.equals(".exe") || lower.equals(".com") || lower.equals(".bat") || lower.equals(".cmd")) {
                    extensions.add(lower);
                }
            }

            extensions.sort((a, b) -> Boolean.compare(isBatchName(a), isBatchName(b)));
        } else {
            extensions.add("");
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            String trimmed = dir.trim().replace("\"", "");
            if (trimmed.isEmpty()) {
                continue;
            }

            for (String ext : extensions) {
                try {
                    Path candidate = Path.of(trimmed, "yt-dlp" + ext);
                    if (Files.isRegularFile(candidate) && (windows || Files.isExecutable(candidate))) {
                        return candidate.toAbsolutePath();
                    }
                } catch (RuntimeException ignored) {
                    // An invalid PATH entry.
                }
            }
        }

        return null;
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    private static boolean isBatchName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".bat") || lower.endsWith(".cmd");
    }

    // ---- lists ----

    /** The first {@link #LIST_LIMIT} videos of a playlist. */
    public static List<YoutubeJPGThumbnail> playlist(String playlistId) throws IOException, InterruptedException {
        if (!LIST_ID.matcher(playlistId).matches()) {
            throw new IllegalArgumentException("Invalid playlist id: " + playlistId);
        }

        // A bare playlist id: yt-dlp recognises it, and it needs no '?' or '&' (cmd.exe shims mangle those).
        return parseFlatPlaylist(run(List.of("--flat-playlist", "-J", "--playlist-end", Integer.toString(LIST_LIMIT), "--", playlistId), LIST_TIMEOUT));
    }

    /** The newest {@link #LIST_LIMIT} videos of a channel ({@code @handle}, without the {@code @}). */
    public static List<YoutubeJPGThumbnail> channel(String handle) throws IOException, InterruptedException {
        if (!HANDLE.matcher(handle).matches()) {
            throw new IllegalArgumentException("Invalid channel handle: " + handle);
        }

        String url = "https://www.youtube.com/@" + handle + "/videos";
        return parseFlatPlaylist(run(List.of("--flat-playlist", "-J", "--playlist-end", Integer.toString(LIST_LIMIT), "--", url), LIST_TIMEOUT));
    }

    /** The first {@link #SEARCH_RESULTS} videos YouTube's search finds. */
    public static List<YoutubeJPGThumbnail> search(String query) throws IOException, InterruptedException {
        String clean = cleanQuery(query, isBatch(locate()));
        if (clean.isEmpty()) {
            return List.of();
        }

        return parseFlatPlaylist(run(List.of("--flat-playlist", "-J", "--", "ytsearch" + SEARCH_RESULTS + ":" + clean), LIST_TIMEOUT));
    }

    /**
     * Makes a search query safe to pass as one argument. Control characters are always removed; when yt-dlp is a
     * cmd.exe shim ({@code .bat}/{@code .cmd}), everything but letters, digits, spaces and {@code - _ ' . , :} is,
     * because cmd.exe would interpret it.
     */
    static String cleanQuery(String query, boolean batch) {
        if (query == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        query.codePoints().forEach(c -> {
            boolean keep = batch
                    ? Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '_' || c == '\'' || c == '.' || c == ',' || c == ':'
                    : !Character.isISOControl(c);
            builder.appendCodePoint(keep ? c : ' ');
        });

        String clean = builder.toString().replaceAll("\\s+", " ").trim();
        return clean.length() > 100 ? clean.substring(0, 100).trim() : clean;
    }

    /**
     * Videos of {@code yt-dlp --flat-playlist -J} output, in order, without duplicates, private or deleted entries.
     * Thumbnails use the video id ({@link YoutubeJPGThumbnail#fullUrl}), as upstream did.
     */
    public static List<YoutubeJPGThumbnail> parseFlatPlaylist(String json) throws YtDlpException {
        int start = json.indexOf('{');
        if (start < 0) {
            throw new YtDlpException("yt-dlp printed no JSON", "");
        }

        JsonArray entries;
        try {
            JsonElement root = JsonParser.parseString(json.substring(start));
            JsonElement element = root.isJsonObject() ? root.getAsJsonObject().get("entries") : null;
            entries = element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
        } catch (JsonParseException | IllegalStateException exception) {
            throw new YtDlpException("Unreadable yt-dlp output: " + exception.getMessage(), "");
        }

        List<YoutubeJPGThumbnail> videos = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JsonElement element : entries) {
            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject entry = element.getAsJsonObject();
            String id = string(entry, "id");
            String title = string(entry, "title");
            String availability = string(entry, "availability");
            if (!YoutubeUtil.isVideoId(id) || title == null || title.isBlank()
                    || title.equals("[Private video]") || title.equals("[Deleted video]")
                    || "private".equals(availability) || "needs_auth".equals(availability) || "subscriber_only".equals(availability)
                    || !seen.add(id)) {
                continue;
            }

            videos.add(new YoutubeJPGThumbnail(id, title));
        }

        return videos;
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    // ---- stream URLs ----

    /** A direct URL of the video's best m4a (AAC) audio. Valid for a few hours ({@link #expiryMillis}). */
    public static URL audioStreamUrl(String videoId) throws IOException, InterruptedException {
        if (!YoutubeUtil.isVideoId(videoId)) {
            throw new IllegalArgumentException("Invalid video id: " + videoId);
        }

        String output = run(List.of("-f", "bestaudio[ext=m4a]", "-g", "--no-playlist", "--", videoId), URL_TIMEOUT);
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("https://")) {
                try {
                    return URI.create(trimmed).toURL();
                } catch (IllegalArgumentException | MalformedURLException exception) {
                    throw new YtDlpException("yt-dlp printed an invalid URL", "");
                }
            }
        }

        throw new YtDlpException("yt-dlp printed no URL", "");
    }

    /** When a googlevideo URL stops working ({@code expire=} parameter), or one hour from now if it does not say. */
    public static long expiryMillis(URL url, long nowMillis) {
        Matcher matcher = EXPIRE.matcher(url.toString());
        if (matcher.find()) {
            return Long.parseLong(matcher.group(1)) * 1000L;
        }

        return nowMillis + TimeUnit.HOURS.toMillis(1L);
    }

    // ---- running ----

    private static boolean isBatch(Path executable) {
        return executable != null && isBatchName(executable.getFileName().toString());
    }

    /** Runs yt-dlp with {@code args} and returns its standard output. */
    static String run(List<String> args, Duration timeout) throws IOException, InterruptedException {
        Path executable = locate();
        if (executable == null) {
            throw new YtDlpException("yt-dlp is not installed", "");
        }

        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.addAll(BASE_ARGS);
        command.addAll(args);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().put("PYTHONUTF8", "1");
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        long started = System.nanoTime();
        Process process = builder.start();
        process.getOutputStream().close();
        Collector stdout = new Collector(process.getInputStream(), MAX_OUTPUT, "stdout");
        Collector stderr = new Collector(process.getErrorStream(), 1 << 20, "stderr");
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                kill(process, stdout, stderr);
                throw new YtDlpException("yt-dlp timed out after " + timeout.toSeconds() + " s", stderr.text());
            }

            stdout.thread.join(5000L);
            stderr.thread.join(5000L);
        } catch (InterruptedException exception) {
            kill(process, stdout, stderr);
            throw exception;
        }

        LOGGER.debug("yt-dlp {} finished in {} ms", args, (System.nanoTime() - started) / 1_000_000L);
        if (process.exitValue() != 0) {
            YtDlpException exception = new YtDlpException("yt-dlp exited with code " + process.exitValue(), stderr.text());
            LOGGER.warn("yt-dlp failed: {}", exception.reason());
            throw exception;
        }

        if (stdout.overflow) {
            throw new YtDlpException("yt-dlp output is too large", "");
        }

        return stdout.text();
    }

    /**
     * Kills yt-dlp and its children (a cmd.exe shim starts Python, which must die too), then waits briefly for them
     * and for the output readers, so no thread outlives the call. Clears the interrupt flag of the calling thread.
     */
    private static void kill(Process process, Collector... collectors) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        Thread.interrupted();
        try {
            process.waitFor(2L, TimeUnit.SECONDS);
            for (Collector collector : collectors) {
                collector.thread.join(1000L);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** Drains one output stream of the process on a daemon thread, keeping at most {@code limit} bytes. */
    private static final class Collector implements Runnable {
        private final InputStream in;
        private final int limit;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final Thread thread;
        private volatile boolean overflow;

        Collector(InputStream in, int limit, String name) {
            this.in = in;
            this.limit = limit;
            this.thread = new Thread(this, "Sigma yt-dlp " + name);
            this.thread.setDaemon(true);
            this.thread.start();
        }

        @Override
        public void run() {
            byte[] buffer = new byte[8192];
            try (InputStream stream = this.in) {
                int read;
                while ((read = stream.read(buffer)) != -1) {
                    synchronized (this.bytes) {
                        int room = this.limit - this.bytes.size();
                        if (read > room) {
                            this.overflow = true;
                        }

                        this.bytes.write(buffer, 0, Math.max(0, Math.min(read, room)));
                    }
                }
            } catch (IOException ignored) {
                // The process was killed.
            }
        }

        String text() {
            synchronized (this.bytes) {
                return this.bytes.toString(StandardCharsets.UTF_8);
            }
        }
    }
}
