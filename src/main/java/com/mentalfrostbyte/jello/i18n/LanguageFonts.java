package com.mentalfrostbyte.jello.i18n;

import com.mojang.logging.LogUtils;
import java.awt.Font;
import java.io.ByteArrayInputStream;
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
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The fonts Jello downloads for languages its own faces draw badly (beta 5).
 *
 * <p>Which font each language gets:
 * <ul>
 *   <li>Inter: Polish and Russian letters the Helvetica Neue faces lack.</li>
 *   <li>Noto Sans SC: Chinese.</li>
 *   <li>Noto Sans JP: Japanese.</li>
 * </ul>
 * All are SIL OFL 1.1, unmodified. Their licences are in the jar under {@code META-INF/licenses} and on the Credits
 * screen.
 *
 * <p>How they are fetched and kept:
 * <ul>
 *   <li>A font is fetched only when the language in use needs it: picked in Jello Settings, or Minecraft's language by
 *   default. It comes from Google Fonts' repository at a pinned commit.</li>
 *   <li>It is kept in one cache folder shared with the launcher, so whichever app fetched it first, the other reuses
 *   it: {@code %LOCALAPPDATA%\Jello\fonts}, {@code ~/Library/Caches/Jello/fonts} or {@code ~/.cache/Jello/fonts}. The
 *   environment variable {@code JELLO_FONT_CACHE} overrides the folder.</li>
 *   <li>Its size and SHA-256 are checked every time before use. A file that doesn't match is deleted and fetched
 *   again once.</li>
 *   <li>The files are variable fonts, cut here to the weights of Jello's light, regular and medium faces
 *   ({@link VariableFontInstance}). Their stems were measured against the Jello faces' at 200 px.</li>
 * </ul>
 *
 * <p>Until a font is in place, or offline, {@link FallbackFonts} uses the system fonts and then Minecraft's own, so
 * nothing shows as a box.
 */
public final class LanguageFonts {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** google/fonts at the commit the fonts were checked at. */
    static final String COMMIT = "f8656d9819bfc7754f09a597410c58825a5efcfc";
    private static final String SOURCE = "https://raw.githubusercontent.com/google/fonts/" + COMMIT + "/ofl";

    /** A downloadable font, with the wght values that match Jello's light, regular and medium faces. */
    public enum Pack {
        INTER("Inter", "inter", "Inter[opsz,wght].ttf", 876_576L, "29160a80ff49ddcab2c97711247e08b1fab27a484a329ce8b813d820dc559031",
                300, 400, 520),
        NOTO_SANS_SC("Noto Sans SC", "notosanssc", "NotoSansSC[wght].ttf", 17_772_300L,
                "a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da", 320, 400, 520),
        NOTO_SANS_JP("Noto Sans JP", "notosansjp", "NotoSansJP[wght].ttf", 9_589_900L,
                "c2f3b4d463500a2ddcd3849cded1fceeb9fd6d1c32e6cbecd568453ba50fc68f", 320, 400, 520);

        private final String title;
        private final String folder;
        private final String file;
        private final long size;
        private final String sha256;
        private final int[] weights;

        Pack(String title, String folder, String file, long size, String sha256, int... weights) {
            this.title = title;
            this.folder = folder;
            this.file = file;
            this.size = size;
            this.sha256 = sha256;
            this.weights = weights;
        }

        public String title() {
            return this.title;
        }

        /** The file's name, upstream and in the cache. */
        public String file() {
            return this.file;
        }

        /** Where it is downloaded from ({@code JELLO_FONT_BASE_URL} replaces the repository part, for tests). */
        String url() {
            String base = System.getenv("JELLO_FONT_BASE_URL");
            base = base == null || base.isBlank() ? SOURCE : base.replaceAll("/+$", "");
            return base + "/" + this.folder + "/" + this.file.replace("[", "%5B").replace("]", "%5D");
        }

        /** google/fonts' page for the font at the pinned commit. */
        public String page() {
            return "https://github.com/google/fonts/tree/" + COMMIT + "/ofl/" + this.folder;
        }
    }

    /** Where a pack is: not asked for, downloading, in use, or it couldn't be had this time. */
    public enum State {
        NONE,
        DOWNLOADING,
        READY,
        FAILED
    }

    private static final Map<Pack, State> STATES = new EnumMap<>(Pack.class);
    private static final Map<Pack, Font[]> FONTS = new EnumMap<>(Pack.class);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Jello language fonts");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private static volatile int version;

    private LanguageFonts() {
    }

    /** The font a language needs beyond Jello's own faces, or null when they have all its letters. */
    public static @Nullable Pack forLanguage(JelloLanguage language) {
        return switch (language) {
            case POLISH, RUSSIAN -> Pack.INTER;
            case CHINESE_SIMPLIFIED -> Pack.NOTO_SANS_SC;
            case JAPANESE -> Pack.NOTO_SANS_JP;
            default -> null;
        };
    }

    public static synchronized State state(Pack pack) {
        return STATES.getOrDefault(pack, State.NONE);
    }

    /** Changes each time a pack comes into use. */
    public static int version() {
        return version;
    }

    /**
     * Gets {@code pack} ready in the background: from the cache when it is there and intact, else downloaded. Does
     * nothing while it is on its way or in use. After a failure it tries again: the player picked the language again.
     */
    public static synchronized void request(Pack pack) {
        if (STATES.containsKey(pack) && state(pack) != State.FAILED) {
            return;
        }
        STATES.put(pack, State.NONE);
        WORKER.execute(() -> load(pack));
    }

    /** {@code pack} at the weight of a Jello face, at 1 px; null until it is ready. */
    public static synchronized @Nullable Font font(Pack pack, FallbackFonts.Weight weight) {
        Font[] fonts = FONTS.get(pack);
        return fonts == null ? null : fonts[weight.ordinal()];
    }

    private static synchronized void set(Pack pack, State state) {
        STATES.put(pack, state);
    }

    private static void load(Pack pack) {
        try {
            Path dir = cacheDir();
            Path file = dir.resolve(pack.file);
            byte[] bytes = Files.exists(file) ? verified(pack, Files.readAllBytes(file)) : null;
            if (bytes == null && Files.exists(file)) {
                LOGGER.warn("Jello: {} in the font cache doesn't match its checksum; downloading it again", pack.file);
                deleteQuietly(file);
            }
            if (bytes == null) {
                set(pack, State.DOWNLOADING);
                bytes = download(pack, dir, file);
            }
            if (bytes == null) {
                set(pack, State.FAILED);
                return;
            }

            Font[] fonts = new Font[pack.weights.length];
            for (int i = 0; i < fonts.length; i++) {
                Map<String, Float> location = Map.of("wght", (float) pack.weights[i]);
                fonts[i] = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(VariableFontInstance.instance(bytes, location)));
            }
            synchronized (LanguageFonts.class) {
                FONTS.put(pack, fonts);
                STATES.put(pack, State.READY);
                version++;
            }
            LOGGER.info("Jello: {} is in use for this language", pack.title);
        } catch (Exception | LinkageError e) {
            LOGGER.warn("Jello: couldn't get {} ready; the system's fonts stand in", pack.title, e);
            set(pack, State.FAILED);
        }
    }

    /** Downloads {@code pack} into the cache; its bytes when they match, else null (nothing is left behind then). */
    private static byte @Nullable [] download(Pack pack, Path dir, Path file) throws IOException, InterruptedException {
        Files.createDirectories(dir);
        Path part = dir.resolve(pack.file + "." + ProcessHandle.current().pid() + "-" + System.nanoTime() + ".part");
        try {
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(pack.url())).timeout(Duration.ofMinutes(10))
                    .header("User-Agent", "Jello").GET().build();
            HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(part));
            if (response.statusCode() != 200) {
                LOGGER.warn("Jello: downloading {} failed: HTTP {}", pack.title, response.statusCode());
                return null;
            }
            byte[] bytes = verified(pack, Files.readAllBytes(part));
            if (bytes == null) {
                LOGGER.warn("Jello: the downloaded {} doesn't match its checksum; not using it", pack.title);
                return null;
            }
            try {
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                // The launcher may hold the file open; its copy is the same file.
                LOGGER.debug("Jello: kept the cached {} in place ({})", pack.file, e.toString());
            }
            return bytes;
        } catch (IOException e) {
            LOGGER.warn("Jello: downloading {} failed: {}", pack.title, e.toString());
            return null;
        } finally {
            deleteQuietly(part);
        }
    }

    /** {@code bytes} when they are the pack's exact file (size and SHA-256), else null. */
    static byte @Nullable [] verified(Pack pack, byte[] bytes) {
        if (bytes.length != pack.size) {
            return null;
        }
        try {
            String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return sha.equals(pack.sha256) ? bytes : null;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The Credits screen's text with these fonts and their licence put in before its closing line. Inter and the Noto
     * fonts share the OFL's text: each copyright line, then the licence once.
     */
    public static String withCredits(String credits) {
        StringBuilder fonts = new StringBuilder("Fonts Jello downloads for some languages, unmodified, under the SIL Open Font License 1.1:\n \n");
        for (Pack pack : Pack.values()) {
            fonts.append(pack.title).append(": ").append(pack.page()).append('\n');
        }
        fonts.append(" \n");
        String inter = licence("inter-OFL-1.1.txt");
        String noto = licence("noto-sans-sc-OFL-1.1.txt");
        String marker = "This Font Software is licensed";
        if (inter != null && noto != null && inter.contains(marker) && noto.contains(marker)) {
            fonts.append(inter.substring(0, inter.indexOf(marker)).trim()).append(" (Inter)\n");
            fonts.append(noto.substring(0, noto.indexOf(marker)).trim()).append(" (Noto Sans SC, Noto Sans JP)\n \n");
            fonts.append(inter.substring(inter.indexOf(marker)).replaceAll("(?m)^$", " ").stripTrailing()).append("\n \n");
        }
        fonts.append(" ----------------- \n \n \n");
        int end = credits.lastIndexOf("Thank you for using Jello");
        return end < 0 ? credits + "\n \n" + fonts : credits.substring(0, end) + fonts + credits.substring(end);
    }

    private static @Nullable String licence(String file) {
        try (InputStream in = LanguageFonts.class.getResourceAsStream("/META-INF/licenses/" + file)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "");
        } catch (IOException e) {
            return null;
        }
    }

    /** The cache folder shared with the launcher. */
    static Path cacheDir() {
        String override = System.getenv("JELLO_FONT_CACHE");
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
        return base.resolve("Jello").resolve("fonts");
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            LOGGER.debug("Jello: couldn't delete {} ({})", path.getFileName(), e.toString());
        }
    }
}
