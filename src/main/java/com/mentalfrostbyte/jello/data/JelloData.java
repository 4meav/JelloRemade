package com.mentalfrostbyte.jello.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mojang.logging.LogUtils;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Jello data: parts of the client that change without a new release (online data, after beta 5). The launcher reads the
 * same data and shares the cache, as with the language fonts.
 *
 * <p>Where it is: one GitHub release with the fixed tag {@code data}. Its {@code jello-data.json} (schema
 * {@code jello-data/1}) lists the parts, each a file of that release with its SHA-256 and size:
 * <ul>
 *   <li>{@code lang} ({@code app: client}): a language pack, the same JSON as the built-in English file. Only English is
 *   inside the jar ({@link com.mentalfrostbyte.jello.i18n.LanguagePacks}).</li>
 *   <li>{@code server_rules}: the Jello Legit rules; used when its revision is newer than the jar's.</li>
 *   <li>{@code addons}: the add-on list of one Minecraft version, for the ViaFabric hint.</li>
 *   <li>{@code plugins}: the plugin store's list ({@link com.mentalfrostbyte.jello.plugin.store.PluginStore}).</li>
 * </ul>
 * Other kinds (news, notices) are the launcher's and are left alone here. Unknown kinds and fields are ignored.
 *
 * <p>How it is kept:
 * <ul>
 *   <li>The cache folder is shared with the launcher: {@code JELLO_DATA_CACHE}, else {@code %LOCALAPPDATA%\Jello\data},
 *   {@code ~/Library/Caches/Jello/data} or {@code ~/.cache/Jello/data}. It holds the last good index and the part
 *   files under their own names.</li>
 *   <li>A part is checked against the index (size and SHA-256) every time before use; one that doesn't match is not
 *   used. Files are written to a {@code .part} file first and then renamed, so neither app reads half a file.</li>
 *   <li>The index is read at game start and parts are fetched on a background thread, never on the render thread.
 *   Offline, the last good copy is used, else what is in the jar.</li>
 *   <li>{@code JELLO_DATA_URL} replaces the index address (tests: a local server, or a {@code file:} address).</li>
 * </ul>
 */
public final class JelloData {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The index of the fixed {@code data} release. */
    public static final String DEFAULT_URL = "https://github.com/4meav/JelloRemade/releases/download/data/jello-data.json";
    public static final String INDEX = "jello-data.json";
    static final String SCHEMA = "jello-data/1";
    /** The kind of the plugin store's list. */
    public static final String PLUGINS = "plugins";
    /** Part files carry their revision: {@code addons-26.4.1.r3.json}. */
    private static final Pattern REVISION_FILE = Pattern.compile(".*\\.r(\\d+)\\.json");

    /** One part of the index. {@code json} keeps every field, for the ones only one kind has. */
    public record Part(String kind, String file, String sha256, long size, String changed, JsonObject json) {
        public String str(String name) {
            JsonElement value = this.json.get(name);
            return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
        }

        public long num(String name, long fallback) {
            JsonElement value = this.json.get(name);
            try {
                return value != null && value.isJsonPrimitive() ? value.getAsLong() : fallback;
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }

    /** The index: its revision and the parts that passed the checks. */
    public record Index(int revision, String published, List<Part> parts) {
    }

    /** Where a part's download is. */
    public enum State {
        NONE,
        DOWNLOADING,
        READY,
        FAILED
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Jello data");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<String, State> STATES = new ConcurrentHashMap<>();
    private static final Map<String, Float> PROGRESS = new ConcurrentHashMap<>();
    /** Parts known to be in the cache and intact, by SHA-256 (so the screens don't hash files every frame). */
    private static final Map<String, Boolean> PRESENT = new ConcurrentHashMap<>();

    private static volatile @Nullable Index index;
    private static volatile int version;
    private static volatile @Nullable String minecraft;
    private static volatile @Nullable Path cacheOverride;
    private static volatile @Nullable String clientVersion;
    private static volatile boolean offline;
    /** When the newest index was last read online (by this game or the launcher), in epoch milliseconds; 0 when it never was. */
    private static volatile long checkedAt;

    private JelloData() {
    }

    // =====================================================================================================
    // Start-up and refresh
    // =====================================================================================================

    /**
     * At game start: reads the last good index from the cache, then fetches the newest one and the parts the client
     * uses at once (server rules, this Minecraft version's add-on list), all in the background.
     */
    public static void start(String minecraftVersion) {
        minecraft = minecraftVersion;
        WORKER.execute(() -> {
            loadCached();
            refreshNow();
            fetchWanted();
        });
    }

    /** Fetches the newest index (and the parts used at once) in the background. */
    public static void refresh() {
        refresh(() -> {
        });
    }

    /** {@link #refresh()}, then {@code after} on the data thread, whether anything new came or not. */
    public static void refresh(Runnable after) {
        WORKER.execute(() -> {
            refreshNow();
            fetchWanted();
            after.run();
        });
    }

    /** The last look for new data got no answer, so the last good copy is in use. */
    public static boolean offline() {
        return offline;
    }

    /** When the data was last checked online (by this game or the launcher), in epoch milliseconds; 0 when it never was. */
    public static long checkedAt() {
        return checkedAt;
    }

    /** Called after the index or a part changed (on the data thread: hand screen work to the render thread). */
    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    /** Changes each time the index or a part in the cache changes. */
    public static int version() {
        return version;
    }

    /** The index in use: the newest fetched this session, else the cache's; null before either is read. */
    public static @Nullable Index index() {
        return index;
    }

    /** The Minecraft version given to {@link #start}, or null (tests, before start). */
    public static @Nullable String minecraft() {
        return minecraft;
    }

    private static void loadCached() {
        try {
            Path file = cacheDir().resolve(INDEX);
            if (Files.exists(file)) {
                Index cached = parseIndex(Files.readString(file, StandardCharsets.UTF_8));
                if (cached != null && index == null) {
                    // Every answer writes the file, so its time is the last answer's.
                    checkedAt = Files.getLastModifiedTime(file).toMillis();
                    use(cached);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Jello data: couldn't read the cached index ({})", e.toString());
        }
    }

    private static void refreshNow() {
        boolean answered = false;
        try {
            byte[] bytes = get(indexUrl(), -1, null);
            if (bytes == null) {
                return;
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            Index fresh = parseIndex(text);
            if (fresh == null) {
                LOGGER.warn("Jello data: the index isn't a {} file; keeping the last good one", SCHEMA);
                return;
            }
            answered = true;
            checkedAt = System.currentTimeMillis();
            Index old = index;
            if (old != null && old.revision() > fresh.revision()) {
                return;
            }
            write(cacheDir(), INDEX, bytes);
            if (old == null || old.revision() != fresh.revision() || !old.parts().equals(fresh.parts())) {
                use(fresh);
                prune(fresh);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Jello data: couldn't check for new data ({}); using the last good copy", e.toString());
        } finally {
            offline = !answered;
        }
    }

    /** The parts the client needs without being asked: the server rules, this Minecraft version's add-on list and the plugin store's list. */
    private static void fetchWanted() {
        Index current = index;
        if (current == null) {
            return;
        }
        for (Part part : current.parts()) {
            if (part.kind().equals("server_rules") || part.kind().equals(PLUGINS) || part.kind().equals("addons") && part.str("minecraft").equals(minecraft)) {
                if (!present(part)) {
                    fetchNow(part);
                }
            }
        }
    }

    private static void use(Index fresh) {
        index = fresh;
        PRESENT.clear();
        changed();
    }

    private static void changed() {
        version++;
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                LOGGER.warn("Jello data: a listener failed", e);
            }
        }
    }

    // =====================================================================================================
    // Parts
    // =====================================================================================================

    /** The first part of {@code kind} that {@code test} accepts, or null. */
    public static @Nullable Part part(String kind, Predicate<Part> test) {
        Index current = index;
        if (current == null) {
            return null;
        }
        for (Part part : current.parts()) {
            if (part.kind().equals(kind) && test.test(part)) {
                return part;
            }
        }
        return null;
    }

    /** The add-on list of {@code minecraftVersion}, when the running client is new enough for it; else null. */
    public static @Nullable Part addonsFor(String minecraftVersion) {
        return part("addons", p -> p.str("minecraft").equals(minecraftVersion) && atLeast(clientVersion(), p.str("client_min")));
    }

    /** True when {@code part}'s file is in the cache and intact (remembered until the data changes). */
    public static boolean present(Part part) {
        return PRESENT.computeIfAbsent(part.sha256(), sha -> cached(part) != null);
    }

    /** {@code part}'s bytes from the cache when they are its exact file, else null. Reads the disk: not every frame. */
    public static byte @Nullable [] cached(Part part) {
        try {
            Path file = cacheDir().resolve(part.file());
            return Files.exists(file) ? verified(part, Files.readAllBytes(file)) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static State state(Part part) {
        return STATES.getOrDefault(part.file(), present(part) ? State.READY : State.NONE);
    }

    /** How much of {@code part} has arrived while it downloads, from 0 to 1. */
    public static float progress(Part part) {
        return PROGRESS.getOrDefault(part.file(), 0.0F);
    }

    /**
     * Gets {@code part} into the cache in the background. Does nothing while it is on its way or already there; after a
     * failure it tries again (the player asked again).
     */
    public static void request(Part part) {
        State state = STATES.get(part.file());
        if (state == State.DOWNLOADING || state == State.READY && present(part)) {
            return;
        }
        STATES.put(part.file(), State.DOWNLOADING);
        PROGRESS.put(part.file(), 0.0F);
        WORKER.execute(() -> {
            if (present(part)) {
                STATES.put(part.file(), State.READY);
                return;
            }
            fetchNow(part);
        });
    }

    private static void fetchNow(Part part) {
        STATES.put(part.file(), State.DOWNLOADING);
        try {
            byte[] bytes = get(partUrl(indexUrl(), part.file()), part.size(), fraction -> PROGRESS.put(part.file(), fraction));
            byte[] good = bytes == null ? null : verified(part, bytes);
            if (good == null) {
                if (bytes != null) {
                    LOGGER.warn("Jello data: the downloaded {} doesn't match the index; not using it", part.file());
                }
                STATES.put(part.file(), State.FAILED);
                return;
            }
            write(cacheDir(), part.file(), good);
            PRESENT.put(part.sha256(), true);
            STATES.put(part.file(), State.READY);
            changed();
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Jello data: couldn't download {} ({})", part.file(), e.toString());
            STATES.put(part.file(), State.FAILED);
        }
    }

    // =====================================================================================================
    // Index and checks
    // =====================================================================================================

    /** The index in {@code text}, with only the parts that pass the checks; null when it isn't a {@code jello-data/1} file. */
    public static @Nullable Index parseIndex(String text) {
        JsonObject root;
        try {
            JsonElement json = JsonParser.parseString(text);
            if (!json.isJsonObject()) {
                return null;
            }
            root = json.getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        if (!SCHEMA.equals(str(root, "schema"))) {
            return null;
        }
        List<Part> parts = new ArrayList<>();
        JsonElement list = root.get("parts");
        if (list != null && list.isJsonArray()) {
            for (JsonElement element : list.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject o = element.getAsJsonObject();
                String file = str(o, "file");
                String sha = str(o, "sha256").toLowerCase(Locale.ROOT);
                long size = num(o, "size");
                if (str(o, "kind").isEmpty() || !safeName(file) || !sha.matches("[0-9a-f]{64}") || size <= 0) {
                    continue;
                }
                parts.add(new Part(str(o, "kind"), file, sha, size, str(o, "changed"), o));
            }
        }
        return new Index((int) num(root, "revision"), str(root, "published"), Collections.unmodifiableList(parts));
    }

    /** A part's file name: a plain name, never a path. */
    static boolean safeName(String file) {
        return !file.isEmpty() && !file.contains("/") && !file.contains("\\") && !file.contains("..") && !file.equals(INDEX)
                && file.chars().allMatch(c -> c > 32 && c < 127 && c != ':');
    }

    /** {@code bytes} when they are the part's exact file (size and SHA-256), else null. */
    public static byte @Nullable [] verified(Part part, byte[] bytes) {
        if (bytes.length != part.size()) {
            return null;
        }
        return sha256(bytes).equals(part.sha256()) ? bytes : null;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String str(JsonObject o, String name) {
        JsonElement value = o.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static long num(JsonObject o, String name) {
        JsonElement value = o.get(name);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsLong() : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    // =====================================================================================================
    // Versions
    // =====================================================================================================

    /** True when {@code have} is at least {@code min}; an empty {@code min} is always met. */
    public static boolean atLeast(String have, String min) {
        return min == null || min.isBlank() || compareVersions(have, min) >= 0;
    }

    /**
     * Compares versions like {@code 6.0.0-beta.5}: the numbers first, then a version with a pre-release part is older
     * than the same version without one; pre-release parts compare number to number and word to word.
     */
    public static int compareVersions(String a, String b) {
        String[] x = split(a);
        String[] y = split(b);
        int c = compareParts(x[0].split("\\."), y[0].split("\\."), true);
        if (c != 0) {
            return c;
        }
        if (x[1].isEmpty() || y[1].isEmpty()) {
            return x[1].isEmpty() == y[1].isEmpty() ? 0 : x[1].isEmpty() ? 1 : -1;
        }
        return compareParts(x[1].split("\\."), y[1].split("\\."), false);
    }

    private static String[] split(String version) {
        String v = version == null ? "" : version.trim();
        if (v.startsWith("v") || v.startsWith("V")) {
            v = v.substring(1);
        }
        int plus = v.indexOf('+');
        if (plus >= 0) {
            v = v.substring(0, plus);
        }
        int dash = v.indexOf('-');
        return dash < 0 ? new String[] {v, ""} : new String[] {v.substring(0, dash), v.substring(dash + 1)};
    }

    private static int compareParts(String[] x, String[] y, boolean padWithZero) {
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            if (!padWithZero && (i >= x.length || i >= y.length)) {
                return Integer.compare(x.length, y.length);
            }
            String p = i < x.length ? x[i] : "0";
            String q = i < y.length ? y[i] : "0";
            boolean pn = p.matches("\\d+");
            boolean qn = q.matches("\\d+");
            int c;
            if (pn && qn) {
                c = Long.compare(Long.parseLong(p), Long.parseLong(q));
            } else if (pn != qn) {
                c = pn ? -1 : 1;
            } else {
                c = p.compareTo(q);
            }
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    /**
     * The running client's release version ({@code 6.0.0-beta.6}): what the Jello launcher recorded next to the jar,
     * else what the jar was built as ({@code META-INF/jello/release.txt}), else {@link Client#RELEASE_TARGET}.
     */
    public static String clientVersion() {
        String known = clientVersion;
        if (known == null) {
            known = findClientVersion();
            clientVersion = known;
        }
        return known;
    }

    private static String findClientVersion() {
        try {
            var origin = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("sigma")
                    .flatMap(container -> container.getOrigin().getPaths().stream().findFirst());
            if (origin.isPresent() && Files.isRegularFile(origin.get())) {
                Path record = origin.get().toAbsolutePath().getParent().resolve(".jello-client.json");
                if (Files.isRegularFile(record)) {
                    JsonElement json = JsonParser.parseString(Files.readString(record, StandardCharsets.UTF_8));
                    String recorded = json.isJsonObject() ? str(json.getAsJsonObject(), "version") : "";
                    if (!recorded.isBlank()) {
                        return recorded.trim();
                    }
                }
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.debug("Jello data: no launcher record of the client version ({})", e.toString());
        }
        try (InputStream in = JelloData.class.getResourceAsStream("/META-INF/jello/release.txt")) {
            if (in != null) {
                String built = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
                if (!built.isEmpty()) {
                    return built;
                }
            }
        } catch (IOException e) {
            LOGGER.debug("Jello data: couldn't read release.txt ({})", e.toString());
        }
        return Client.RELEASE_TARGET;
    }

    // =====================================================================================================
    // Files and network
    // =====================================================================================================

    static String indexUrl() {
        String override = System.getenv("JELLO_DATA_URL");
        if (override == null || override.isBlank()) {
            return DEFAULT_URL;
        }
        String url = override.trim();
        return url.endsWith("/") ? url + INDEX : url;
    }

    /** A part's address: next to the index. */
    static String partUrl(String indexUrl, String file) {
        return indexUrl.substring(0, indexUrl.lastIndexOf('/') + 1) + file;
    }

    /** The bytes at {@code url} ({@code https:} or {@code file:}), or null on an HTTP error. */
    private static byte @Nullable [] get(String url, long expected, java.util.function.@Nullable Consumer<Float> progress)
            throws IOException {
        if (url.startsWith("file:")) {
            Path path = Path.of(URI.create(url));
            return Files.exists(path) ? Files.readAllBytes(path) : null;
        }
        if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) {
            throw new IOException("not an https address");
        }
        try {
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(2)).header("User-Agent", "Jello").GET().build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body()) {
                if (response.statusCode() != 200) {
                    LOGGER.info("Jello data: {} answered HTTP {}", url.substring(url.lastIndexOf('/') + 1), response.statusCode());
                    return null;
                }
                long limit = expected > 0 ? expected : 8L << 20;
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(limit, 1 << 20));
                byte[] buffer = new byte[16384];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    if (out.size() > limit) {
                        throw new IOException("bigger than expected");
                    }
                    if (progress != null && expected > 0) {
                        progress.accept(Math.min(1.0F, out.size() / (float) expected));
                    }
                }
                return out.toByteArray();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage());
        }
    }

    /** Writes {@code bytes} as {@code name} in {@code dir}: a {@code .part} file first, then renamed over the old one. */
    static void write(Path dir, String name, byte[] bytes) throws IOException {
        Files.createDirectories(dir);
        Path part = dir.resolve(name + "." + ProcessHandle.current().pid() + "-" + System.nanoTime() + ".part");
        try {
            Files.write(part, bytes);
            try {
                Files.move(part, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                // The launcher may have the file open; its copy is the same file when the index names it.
                LOGGER.debug("Jello data: kept the cached {} in place ({})", name, e.toString());
            }
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /** Deletes cached parts two or more revisions older than {@code fresh} (the launcher may still use the one before). */
    private static void prune(Index fresh) {
        try (var files = Files.list(cacheDir())) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Matcher m = REVISION_FILE.matcher(file.getFileName().toString());
                if (m.matches() && Long.parseLong(m.group(1)) < fresh.revision() - 1L) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Jello data: couldn't tidy the cache ({})", e.toString());
        }
    }

    /** The cache folder shared with the launcher. */
    public static Path cacheDir() {
        Path forced = cacheOverride;
        if (forced != null) {
            return forced;
        }
        String override = System.getenv("JELLO_DATA_CACHE");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home", ".");
        Path base;
        if (os.startsWith("windows")) {
            String local = System.getenv("LOCALAPPDATA");
            base = local != null && !local.isBlank() ? Path.of(local) : Path.of(home, "AppData", "Local");
        } else if (os.startsWith("mac") || os.contains("darwin")) {
            base = Path.of(home, "Library", "Caches");
        } else {
            String xdg = System.getenv("XDG_CACHE_HOME");
            base = xdg != null && !xdg.isBlank() && Path.of(xdg).isAbsolute() ? Path.of(xdg) : Path.of(home, ".cache");
        }
        return base.resolve("Jello").resolve("data");
    }

    // =====================================================================================================
    // Tests
    // =====================================================================================================

    /** For tests: use {@code dir} as the cache, {@code newIndex} as the index, {@code client} as the client version. */
    public static void useForTests(@Nullable Path dir, @Nullable Index newIndex, @Nullable String client, @Nullable String minecraftVersion) {
        cacheOverride = dir;
        index = newIndex;
        clientVersion = client;
        minecraft = minecraftVersion;
        STATES.clear();
        PROGRESS.clear();
        PRESENT.clear();
        version++;
    }
}
