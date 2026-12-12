package com.mentalfrostbyte.jello.util.client.youtube;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The music player's YouTube backend: runs yt-dlp.
 * <ul>
 *   <li>Lists: {@code yt-dlp --flat-playlist -J} on a playlist id, a channel's videos page or {@code ytsearchN:}.</li>
 *   <li>Stream URLs: {@code -f "bestaudio[ext=m4a]" --print id --print urls} on one or many video ids; each URL is
 *   reported as soon as yt-dlp prints it.</li>
 * </ul>
 * Replaces upstream's HTML scraping of YouTube/Google ({@code ThumbnailUtil}) and the youtube-dl wrapper library.
 * <p>
 * <b>Which yt-dlp runs</b> ({@link #launcher()}): the one {@link YtDlpInstaller} downloaded ({@code sigma5/music},
 * the onedir build first), else the first on {@code PATH}. A {@code .bat}/{@code .cmd} shim (pyenv-win's, for
 * instance) is never run when it can be avoided: it costs 2 to 16 s per call in cmd.exe and pyenv before yt-dlp
 * starts. pyenv-win shims are resolved to the selected version's {@code python.exe -m yt_dlp}.
 * <p>
 * Every call blocks, so callers run it off the render thread; each has a timeout and kills the process tree when it
 * expires or the calling thread is interrupted.
 */
public final class YtDlp {
    private static final Logger LOGGER = LogManager.getLogger("Jello Music");
    /** Videos listed per playlist or channel (upstream scraped the first page, about 100). */
    public static final int LIST_LIMIT = 100;
    /**
     * Search results: 18, six rows. Upstream asked Google for 21, but YouTube sends about 20 per page, so a 21st
     * result costs yt-dlp a second request (about 10 s instead of 6 here).
     */
    public static final int SEARCH_RESULTS = 18;
    public static final Duration LIST_TIMEOUT = Duration.ofSeconds(120);
    public static final Duration URL_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_OUTPUT = 32 << 20;
    private static final Pattern LIST_ID = Pattern.compile("[A-Za-z0-9_-]{2,64}");
    private static final Pattern HANDLE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern EXPIRE = Pattern.compile("[?&]expire=(\\d{9,11})(?:&|$)");
    private static final Pattern ERROR_LINE = Pattern.compile("^ERROR: \\[[^]]+] ([A-Za-z0-9_-]{11}): (.*)$");
    private static final List<String> BASE_ARGS = List.of("--ignore-config", "--no-warnings", "--socket-timeout", "15");
    /** List refreshes that may run at once (the player refreshes 8 lists on opening; prefetch has its own limit). */
    private static final Semaphore LIST_SLOTS = new Semaphore(4);

    /**
     * Dev harness only (TODO(release-remove) with {@code MusicTestHarness}): treat yt-dlp as missing, to show the
     * dependency alert without uninstalling it.
     */
    public static volatile boolean pretendMissing;

    private static volatile Launcher launcher;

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

    /** How yt-dlp is started: the command before yt-dlp's own arguments. */
    public record Launcher(Path found, List<String> command, String kind) {
        /** Whether this runs a cmd.exe script (slow, and cmd.exe parses the arguments). */
        public boolean isShim() {
            return isBatchName(this.command.get(0));
        }
    }

    // ---- locating ----

    /** Whether a yt-dlp executable was found. Cheap: file checks only. */
    public static boolean isAvailable() {
        return locate() != null;
    }

    /**
     * The yt-dlp found: the downloaded onedir build, the downloaded single file, else the first on {@code PATH}
     * (which may be a shim; see {@link #launcher()}).
     */
    public static Path locate() {
        if (pretendMissing) {
            return null;
        }

        Path onedir = managedOnedirExecutable();
        if (onedir != null) {
            return onedir;
        }

        Path managed = managedExecutable();
        if (Files.isRegularFile(managed)) {
            return managed;
        }

        return findOnPath(System.getenv("PATH"), System.getenv("PATHEXT"), isWindows());
    }

    /** Where the in-game download puts the single-file yt-dlp: {@code sigma5/music/yt-dlp} ({@code .exe} on Windows). */
    public static Path managedExecutable() {
        return musicDir().resolve(isWindows() ? "yt-dlp.exe" : "yt-dlp").toAbsolutePath();
    }

    /** Where the in-game download unpacks the onedir build (which starts faster than the self-extracting file). */
    public static Path managedOnedir() {
        return musicDir().resolve("yt-dlp-onedir").toAbsolutePath();
    }

    /** The onedir build's executable, named by {@code .sigma-exe} in its directory, or null. */
    static Path managedOnedirExecutable() {
        Path dir = managedOnedir();
        try {
            Path marker = dir.resolve(YtDlpInstaller.ONEDIR_MARKER);
            if (!Files.isRegularFile(marker)) {
                return null;
            }

            Path exe = dir.resolve(Files.readString(marker, StandardCharsets.UTF_8).trim()).normalize();
            return exe.startsWith(dir) && Files.isRegularFile(exe) ? exe : null;
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }

    static Path musicDir() {
        File dir = Client.getInstance().file;
        return dir.toPath().resolve("music");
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

    /** How to start the yt-dlp of {@link #locate()}; resolved once per executable found. Null if none. */
    public static Launcher launcher() {
        Path found = locate();
        if (found == null) {
            return null;
        }

        Launcher current = launcher;
        if (current != null && current.found.equals(found)) {
            return current;
        }

        Launcher resolved = resolveLauncher(found, System.getenv("PYENV_VERSION"), Path.of("").toAbsolutePath());
        LOGGER.info("yt-dlp: {} ({})", String.join(" ", resolved.command), resolved.kind);
        launcher = resolved;
        return resolved;
    }

    /**
     * The command for {@code found}: itself, unless it is a pyenv-win shim ({@code <root>/shims/yt-dlp.bat}), which
     * becomes {@code <root>/versions/<version>/python.exe -I -X utf8 -m yt_dlp} (isolated, so the
     * game directory and {@code PYTHON*} variables do not matter; UTF-8 output) (or that version's {@code Scripts/yt-dlp.exe}
     * when yt-dlp is installed elsewhere). The version is pyenv-win's: {@code PYENV_VERSION}, a
     * {@code .python-version} file in {@code workDir} or above, else {@code <root>/version}; the first listed version
     * that has yt-dlp wins.
     */
    static Launcher resolveLauncher(Path found, String pyenvVersion, Path workDir) {
        if (!isBatchName(found.getFileName().toString())) {
            return new Launcher(found, List.of(found.toString()), found.startsWith(managedDirOrNull()) ? "downloaded" : "PATH");
        }

        Path shims = found.getParent();
        Path root = shims == null ? null : shims.getParent();
        if (root != null && shims.getFileName().toString().equalsIgnoreCase("shims") && Files.isDirectory(root.resolve("versions"))) {
            for (String version : pyenvVersions(root, pyenvVersion, workDir)) {
                Path home = root.resolve("versions").resolve(version);
                Path python = home.resolve("python.exe");
                if (Files.isRegularFile(python) && Files.isRegularFile(home.resolve("Lib").resolve("site-packages").resolve("yt_dlp").resolve("__init__.py"))) {
                    return new Launcher(found, List.of(python.toString(), "-I", "-X", "utf8", "-m", "yt_dlp"), "pyenv " + version + " python");
                }

                Path script = home.resolve("Scripts").resolve("yt-dlp.exe");
                if (Files.isRegularFile(script)) {
                    return new Launcher(found, List.of(script.toString()), "pyenv " + version + " script");
                }
            }
        }

        return new Launcher(found, List.of(found.toString()), "shim (slow)");
    }

    private static Path managedDirOrNull() {
        try {
            return musicDir().toAbsolutePath();
        } catch (RuntimeException exception) {
            return Path.of("\u0000-none").toAbsolutePath(); // Client not started (tests).
        }
    }

    private static List<String> pyenvVersions(Path root, String pyenvVersion, Path workDir) {
        String spec = pyenvVersion == null || pyenvVersion.isBlank() ? null : pyenvVersion;
        for (Path dir = workDir; dir != null && spec == null; dir = dir.getParent()) {
            spec = readFirstLines(dir.resolve(".python-version"));
        }

        if (spec == null || spec.isBlank()) {
            spec = readFirstLines(root.resolve("version"));
        }

        List<String> versions = new ArrayList<>();
        if (spec != null) {
            for (String token : spec.split("\\s+")) {
                if (token.matches("[A-Za-z0-9._-]{1,40}")) {
                    versions.add(token);
                }
            }
        }

        return versions;
    }

    private static String readFirstLines(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
        } catch (IOException | RuntimeException exception) {
            return null;
        }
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
        return listSlot(List.of("--flat-playlist", "-J", "--playlist-end", Integer.toString(LIST_LIMIT), "--", playlistId));
    }

    /** The newest {@link #LIST_LIMIT} videos of a channel ({@code @handle}, without the {@code @}). */
    public static List<YoutubeJPGThumbnail> channel(String handle) throws IOException, InterruptedException {
        if (!HANDLE.matcher(handle).matches()) {
            throw new IllegalArgumentException("Invalid channel handle: " + handle);
        }

        String url = "https://www.youtube.com/@" + handle + "/videos";
        return listSlot(List.of("--flat-playlist", "-J", "--playlist-end", Integer.toString(LIST_LIMIT), "--", url));
    }

    private static List<YoutubeJPGThumbnail> listSlot(List<String> args) throws IOException, InterruptedException {
        LIST_SLOTS.acquire();
        try {
            return parseFlatPlaylist(checked(run(args, LIST_TIMEOUT, null)));
        } finally {
            LIST_SLOTS.release();
        }
    }

    /** The first {@link #SEARCH_RESULTS} videos YouTube's search finds. */
    public static List<YoutubeJPGThumbnail> search(String query) throws IOException, InterruptedException {
        Launcher current = launcher();
        String clean = cleanQuery(query, current != null && current.isShim());
        if (clean.isEmpty()) {
            return List.of();
        }

        return parseFlatPlaylist(checked(run(List.of("--flat-playlist", "-J", "--", "ytsearch" + SEARCH_RESULTS + ":" + clean), LIST_TIMEOUT, null)));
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

    /**
     * Looks up direct URLs of the best m4a (AAC) audio of several videos in one yt-dlp process (one start instead of
     * one per video). The URLs are valid for a few hours ({@link #expiryMillis}).
     * {@code onUrl} is called on a reader thread as soon as each URL is printed; videos yt-dlp fails on are left out,
     * with yt-dlp's reason in {@code errors}. Throws only when the process itself fails (timeout, interrupted,
     * nothing printed and a non-zero exit).
     */
    public static void audioStreamUrls(List<String> videoIds, BiConsumer<String, URL> onUrl, Map<String, String> errors)
            throws IOException, InterruptedException {
        Set<String> wanted = new LinkedHashSet<>();
        for (String id : videoIds) {
            if (!YoutubeUtil.isVideoId(id)) {
                throw new IllegalArgumentException("Invalid video id: " + id);
            }

            wanted.add(id);
        }

        List<String> args = new ArrayList<>(List.of("-f", "bestaudio[ext=m4a]", "--no-playlist", "--print", "id", "--print", "urls", "--"));
        args.addAll(wanted);
        UrlLineParser parser = new UrlLineParser(wanted, onUrl);
        Result result = run(args, URL_TIMEOUT, parser);
        for (String line : result.stderr.split("\\R")) {
            Matcher matcher = ERROR_LINE.matcher(line.trim());
            if (matcher.matches() && wanted.contains(matcher.group(1))) {
                errors.put(matcher.group(1), matcher.group(2));
            }
        }

        if (result.exitCode != 0 && parser.found == 0 && errors.isEmpty()) {
            YtDlpException exception = new YtDlpException("yt-dlp exited with code " + result.exitCode, result.stderr);
            LOGGER.warn("yt-dlp failed: {}", exception.reason());
            throw exception;
        }
    }

    /** The installed yt-dlp's version ({@code --version}, e.g. {@code 2026.11.30}), which is also its release tag. */
    public static String version() throws IOException, InterruptedException {
        return checked(run(List.of("--version"), Duration.ofSeconds(30), null)).trim();
    }

    /** Pairs {@code --print id} and {@code --print urls} lines: an id line, then its URL line. */
    static final class UrlLineParser implements Consumer<String> {
        private final Set<String> wanted;
        private final BiConsumer<String, URL> onUrl;
        private String pendingId;
        int found;

        UrlLineParser(Set<String> wanted, BiConsumer<String, URL> onUrl) {
            this.wanted = wanted;
            this.onUrl = onUrl;
        }

        @Override
        public void accept(String raw) {
            String line = raw.trim();
            if (this.wanted.contains(line)) {
                this.pendingId = line;
            } else if (line.startsWith("https://") && this.pendingId != null) {
                try {
                    URL url = URI.create(line.split("\\s+")[0]).toURL();
                    this.found++;
                    this.onUrl.accept(this.pendingId, url);
                } catch (IllegalArgumentException | MalformedURLException exception) {
                    LOGGER.warn("yt-dlp printed an invalid URL for {}", this.pendingId);
                }

                this.pendingId = null;
            }
        }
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

    record Result(int exitCode, String stdout, String stderr) {
    }

    private static String checked(Result result) throws YtDlpException {
        if (result.exitCode != 0) {
            YtDlpException exception = new YtDlpException("yt-dlp exited with code " + result.exitCode, result.stderr);
            LOGGER.warn("yt-dlp failed: {}", exception.reason());
            throw exception;
        }

        return result.stdout;
    }

    /** Runs yt-dlp with {@code args}; {@code onLine} (if any) sees each standard output line as it is printed. */
    static Result run(List<String> args, Duration timeout, Consumer<String> onLine) throws IOException, InterruptedException {
        Launcher current = launcher();
        if (current == null) {
            throw new YtDlpException("yt-dlp is not installed", "");
        }

        List<String> command = new ArrayList<>(current.command);
        command.addAll(BASE_ARGS);
        command.addAll(args);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().put("PYTHONUTF8", "1");
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        builder.directory(musicDirForProcess());
        long started = System.nanoTime();
        Process process = builder.start();
        process.getOutputStream().close();
        Collector stdout = new Collector(process.getInputStream(), MAX_OUTPUT, "stdout", onLine);
        Collector stderr = new Collector(process.getErrorStream(), 1 << 20, "stderr", null);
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
        if (stdout.overflow) {
            throw new YtDlpException("yt-dlp output is too large", "");
        }

        return new Result(process.exitValue(), stdout.text(), stderr.text());
    }

    /** yt-dlp runs in {@code sigma5/music}, so {@code python -m} never picks up modules from the game directory. */
    private static File musicDirForProcess() {
        try {
            Path dir = musicDir();
            Files.createDirectories(dir);
            return dir.toFile();
        } catch (IOException | RuntimeException exception) {
            return null;
        }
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

    /** Drains one output stream of the process on a daemon thread, keeping at most {@code limit} characters. */
    private static final class Collector implements Runnable {
        private final InputStream in;
        private final int limit;
        private final StringBuilder text = new StringBuilder();
        private final Consumer<String> onLine;
        private final Thread thread;
        private volatile boolean overflow;

        Collector(InputStream in, int limit, String name, Consumer<String> onLine) {
            this.in = in;
            this.limit = limit;
            this.onLine = onLine;
            this.thread = new Thread(this, "Sigma yt-dlp " + name);
            this.thread.setDaemon(true);
            this.thread.start();
        }

        @Override
        public void run() {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(this.in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (this.text) {
                        if (this.text.length() + line.length() + 1 > this.limit) {
                            this.overflow = true;
                        } else {
                            this.text.append(line).append('\n');
                        }
                    }

                    if (this.onLine != null) {
                        try {
                            this.onLine.accept(line);
                        } catch (RuntimeException exception) {
                            LOGGER.warn("yt-dlp output handler failed", exception);
                        }
                    }
                }
            } catch (IOException ignored) {
                // The process was killed.
            }
        }

        String text() {
            synchronized (this.text) {
                return this.text.toString();
            }
        }
    }
}
