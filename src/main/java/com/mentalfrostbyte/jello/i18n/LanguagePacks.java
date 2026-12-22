package com.mentalfrostbyte.jello.i18n;

import com.mentalfrostbyte.jello.data.JelloData;
import java.io.InputStreamReader;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * The client's language packs (online data): only English is inside the jar, the other languages are {@code lang}
 * parts of the Jello data ({@link JelloData}), downloaded when the player picks one (or when Minecraft's language is
 * one, for "Same as Minecraft") and kept in the cache shared with the launcher. A pack is used when this client is at
 * least its {@code app_min}; keys it lacks show in English, as before.
 *
 * <p>Development runs still have every language file on the classpath: those count as downloaded.
 */
public final class LanguagePacks {
    /** What a language's row says (board C1). */
    public enum Kind {
        /** English: inside the jar. */
        BUILT_IN,
        /** In the cache (or on a development classpath): it works offline. */
        DOWNLOADED,
        DOWNLOADING,
        /** In the data, not downloaded yet: the row shows its size. */
        AVAILABLE,
        /** The last download failed (offline): picking it again tries again. */
        FAILED,
        /** The data has no pack of it for this client. */
        NONE,
        /** No data read yet (first start, offline). */
        UNKNOWN
    }

    public record Status(Kind kind, float progress, long size, int done) {
    }

    private static final Map<JelloLanguage, Boolean> ON_CLASSPATH = new ConcurrentHashMap<>();

    private LanguagePacks() {
    }

    /** The data's pack of {@code language} for this client, or null. */
    public static JelloData.@Nullable Part part(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH) {
            return null;
        }
        String version = JelloData.clientVersion();
        return JelloData.part("lang", p -> p.str("app").equals("client") && p.str("tag").equals(language.tag())
                && JelloData.atLeast(version, p.str("app_min")));
    }

    public static Status status(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH) {
            return new Status(Kind.BUILT_IN, 1.0F, 0L, 100);
        }
        if (onClasspath(language)) {
            return new Status(Kind.DOWNLOADED, 1.0F, 0L, 100);
        }
        JelloData.Part part = part(language);
        if (part == null) {
            return new Status(JelloData.index() == null ? Kind.UNKNOWN : Kind.NONE, 0.0F, 0L, 0);
        }
        int done = (int) part.num("done", 100L);
        return switch (JelloData.state(part)) {
            case DOWNLOADING -> new Status(Kind.DOWNLOADING, JelloData.progress(part), part.size(), done);
            case FAILED -> new Status(Kind.FAILED, 0.0F, part.size(), done);
            case READY -> new Status(Kind.DOWNLOADED, 1.0F, part.size(), done);
            case NONE -> JelloData.present(part) ? new Status(Kind.DOWNLOADED, 1.0F, part.size(), done)
                    : new Status(Kind.AVAILABLE, 0.0F, part.size(), done);
        };
    }

    /** Starts downloading {@code language}'s pack when there is one and it isn't here yet. */
    public static void request(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH || onClasspath(language)) {
            return;
        }
        JelloData.Part part = part(language);
        if (part != null) {
            JelloData.request(part);
        }
    }

    /**
     * The player picked {@code language}: the index is read again (a newer pack, or the first index after starting
     * offline), then its pack is fetched when it isn't here.
     */
    public static void picked(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH || onClasspath(language)) {
            return;
        }
        JelloData.refresh();
        request(language);
    }

    /** {@code language}'s words from its downloaded pack, or null when it has none here (nothing is downloaded). */
    static @Nullable Map<String, String> cachedWords(JelloLanguage language) {
        JelloData.Part part = part(language);
        byte[] bytes = part == null ? null : JelloData.cached(part);
        if (bytes == null) {
            return null;
        }
        try {
            return JelloText.parse(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** True when the language file is on the classpath (development runs; release jars carry only English). */
    static boolean onClasspath(JelloLanguage language) {
        return ON_CLASSPATH.computeIfAbsent(language,
                l -> LanguagePacks.class.getClassLoader().getResource(JelloText.FOLDER + l.tag() + ".json") != null);
    }

    /** For tests: forget what the classpath had, or say what it has. */
    static void useClasspath(JelloLanguage language, @Nullable Boolean has) {
        if (has == null) {
            ON_CLASSPATH.remove(language);
        } else {
            ON_CLASSPATH.put(language, has);
        }
    }
}
