package com.mentalfrostbyte.jello.i18n;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Jello's own text lookup, so the client can be translated (beta 5).
 *
 * <p>Every new piece of text a player sees goes through here: {@code JelloText.t("studio.library.title", "Library")}.
 * The key names the place; the English text is the fallback and the source the English language file is built from.
 * Arguments are written {@code {0}}, {@code {1}} in the text, so a translation can move them:
 * {@code JelloText.t("ai.mine.count", "{0} of {1}", found, wanted)}.
 *
 * <p>Module names stay English and are never passed through here. So do product names (Jello, Jello Orbit, Jello
 * Studio, Minecraft) and anything saved or typed as a command: translation is for display only.
 *
 * <p>How a word is found:
 * <ol>
 *   <li>The language: the player's choice in Jello Settings → Interface → Language, or by default "Same as Minecraft"
 *   (Minecraft's own language, {@link JelloLanguage#forMinecraft}).</li>
 *   <li>That language's file, flat keys to text, read once when first needed: its language pack from the Jello data
 *   ({@link LanguagePacks}; only English is inside the jar, the others download when picked), or
 *   {@code assets/sigma/i18n/<tag>.json} on a development classpath.</li>
 *   <li>English: the text written in the code. A key missing from a language shows in English.</li>
 * </ol>
 * The English file {@code assets/sigma/i18n/en.json} lists every key with its English text for translators; it is
 * written from the code by {@code JelloTextKeysTest} ({@code JELLO_I18N_WRITE=1 gradlew test --rerun --tests *JelloTextKeysTest}).
 * Beta 5 ships the other eight languages as drafts: {@code assets/sigma/i18n/status/<tag>.json} lists the keys a native
 * speaker has checked, each with a hash of the English it was checked against ({@link #englishHash}), so a review goes
 * stale when the English changes. Jello Settings shows "Draft · N% reviewed" until a language is checked.
 *
 * <p>Safe to call from any thread and before the game has started (it answers in English then).
 */
public final class JelloText {
    /** The {@code config.json} key of the player's choice: a tag from {@link JelloLanguage}, or "" for Same as Minecraft. */
    public static final String CONFIG_KEY = "language";
    static final String FOLDER = "assets/sigma/i18n/";

    private static final Map<JelloLanguage, Map<String, String>> TABLES = new ConcurrentHashMap<>();
    private static final Map<JelloLanguage, Map<String, String>> REVIEWS = new ConcurrentHashMap<>();
    private static final Map<JelloLanguage, java.util.Set<String>> WHOLE = new ConcurrentHashMap<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    /** The player's choice; null until read from {@code config.json}. */
    private static volatile @Nullable String choice;
    /** Developer only: every text is its key. Never saved, so it is off at each start and never in a config code. */
    private static volatile boolean showKeys;

    private JelloText() {
    }

    /** The text for {@code key} in the player's language, or {@code english} when there is no translation. */
    public static String t(String key, String english) {
        if (showKeys) {
            return key;
        }
        JelloLanguage language = language();
        if (language == JelloLanguage.ENGLISH) {
            return english;
        }
        String text = table(language).get(key);
        return text != null ? text : english;
    }

    /** As {@link #t(String, String)}, with {@code {0}}, {@code {1}}, ... replaced by {@code args} in order. */
    public static String t(String key, String english, Object... args) {
        return format(t(key, english), args);
    }

    /** Replaces {@code {n}} with {@code args[n]}; anything else, apostrophes included, stays as written. */
    public static String format(String text, Object... args) {
        if (args == null || args.length == 0 || text.indexOf('{') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            int close = c == '{' ? text.indexOf('}', i) : -1;
            if (close > i + 1) {
                String inside = text.substring(i + 1, close);
                if (inside.chars().allMatch(Character::isDigit)) {
                    int n = Integer.parseInt(inside);
                    if (n < args.length) {
                        out.append(args[n]);
                        i = close + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    // =====================================================================================================
    // The language in use
    // =====================================================================================================

    /**
     * True when {@link #t(String, String)} gives back the English it is handed (English, "Show keys" off): callers
     * that would build a key just to look it up may return their English at once.
     */
    public static boolean untranslated() {
        return !showKeys && language() == JelloLanguage.ENGLISH;
    }

    /** The language Jello's text is in now. */
    public static JelloLanguage language() {
        JelloLanguage chosen = JelloLanguage.byTag(choice());
        return chosen != null ? chosen : JelloLanguage.forMinecraft(minecraftCode());
    }

    /** The player's choice: a language tag, or "" for Same as Minecraft. */
    public static String choice() {
        String value = choice;
        if (value == null) {
            value = readChoice();
            if (value == null) {
                return "";
            }
            choice = value;
        }
        return value;
    }

    /** Picks a language ({@code null} or "" for Same as Minecraft), saves it and tells the listeners. */
    public static void choose(@Nullable JelloLanguage language) {
        String tag = language == null ? "" : language.tag();
        if (tag.equals(choice())) {
            return;
        }
        choice = tag;
        try {
            Client client = Client.getInstance();
            client.config.addProperty(CONFIG_KEY, tag);
            client.saveClientData();
        } catch (RuntimeException exception) {
            Client.logger.warn("Could not save the language choice", exception);
        }
        LanguagePacks.request(language != null ? language : language());
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }

    /**
     * The Jello data changed (a language pack arrived, or a newer index): languages read before their pack was here
     * are read again, and when the one in use was among them the screens are told, on the render thread.
     */
    public static void dataChanged() {
        boolean inUse = false;
        JelloLanguage current = language();
        for (Map.Entry<JelloLanguage, Map<String, String>> entry : TABLES.entrySet()) {
            if (entry.getKey() != JelloLanguage.ENGLISH && entry.getValue().isEmpty() && TABLES.remove(entry.getKey(), entry.getValue())) {
                inUse |= entry.getKey() == current;
            }
        }
        if (!inUse) {
            return;
        }
        WHOLE.clear();
        Runnable tell = () -> {
            for (Runnable listener : LISTENERS) {
                listener.run();
            }
        };
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(tell);
                return;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Tests: no game.
        }
        tell.run();
    }

    /** "Show keys" (Jello Settings, About, Developer): whether every text shows its key instead of its words. */
    public static boolean showKeys() {
        return showKeys;
    }

    /** Turns "Show keys" on or off for this session and tells the listeners, as a language change does. */
    public static void setShowKeys(boolean on) {
        if (showKeys == on) {
            return;
        }
        showKeys = on;
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }

    /** Called after the player picks another language (screens that measure their text once can measure it again). */
    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    /** Minecraft's language as its own menus name it ("English (US)"), or its code when it has no name. */
    public static String minecraftLanguageName() {
        String code = minecraftCode();
        try {
            Minecraft mc = Minecraft.getInstance();
            var info = mc == null ? null : mc.getLanguageManager().getLanguage(code);
            if (info != null) {
                return info.toComponent().getString();
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Before the game is up: the code says enough.
        }
        return code;
    }

    /** Minecraft's language code ({@code en_us}), "en_us" before the game is up. */
    public static String minecraftCode() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getLanguageManager() != null) {
                return mc.getLanguageManager().getSelected();
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Tests and early start-up: English.
        }
        return "en_us";
    }

    private static @Nullable String readChoice() {
        try {
            Client client = Client.getInstance();
            if (client.file == null) {
                return null;
            }
            JsonElement value = client.config.get(CONFIG_KEY);
            return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
        } catch (RuntimeException | LinkageError exception) {
            return null;
        }
    }

    // =====================================================================================================
    // Language files
    // =====================================================================================================

    /** How much of {@code language} has a translation: keys in its file that the English file has, from 0 to 1. */
    public static float translated(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH) {
            return 1.0F;
        }
        Map<String, String> english = table(JelloLanguage.ENGLISH);
        if (english.isEmpty()) {
            return 0.0F;
        }
        Map<String, String> words = table(language);
        int found = 0;
        for (String key : english.keySet()) {
            if (words.containsKey(key)) {
                found++;
            }
        }
        return found / (float) english.size();
    }

    /**
     * How much of {@code language} a native speaker has checked, from 0 to 1: keys in its status file whose English is
     * still the English they were checked against.
     */
    public static float reviewed(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH) {
            return 1.0F;
        }
        Map<String, String> english = table(JelloLanguage.ENGLISH);
        if (english.isEmpty()) {
            return 0.0F;
        }
        Map<String, String> marks = REVIEWS.computeIfAbsent(language, l -> reviews(read("status/" + l.tag() + ".json")));
        int still = 0;
        for (Map.Entry<String, String> mark : marks.entrySet()) {
            String text = english.get(mark.getKey());
            if (text != null && englishHash(text).equals(mark.getValue())) {
                still++;
            }
        }
        return still / (float) english.size();
    }

    /** The hash a review is stamped with: FNV-1a (32 bit) of the English's UTF-8 bytes, as 8 hex digits (the launcher's). */
    public static String englishHash(String english) {
        int hash = 0x811c9dc5;
        for (byte b : english.getBytes(StandardCharsets.UTF_8)) {
            hash ^= b & 0xFF;
            hash *= 0x01000193;
        }
        return String.format("%08x", hash);
    }

    /** A status file's {@code "reviewed"} object: keys to the hash of the English they were checked against. */
    static Map<String, String> reviews(@Nullable JsonObject status) {
        JsonElement reviewed = status == null ? null : status.get("reviewed");
        if (reviewed == null || !reviewed.isJsonObject()) {
            return Map.of();
        }
        Map<String, String> marks = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : reviewed.getAsJsonObject().entrySet()) {
            if (entry.getValue().isJsonPrimitive()) {
                marks.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return Collections.unmodifiableMap(marks);
    }

    /** True when {@code text} is a whole text of the current language or English (not one cut short to fit). */
    static boolean isWholeText(String text) {
        JelloLanguage language = language();
        return WHOLE.computeIfAbsent(language, l -> {
            java.util.Set<String> all = new java.util.HashSet<>(table(JelloLanguage.ENGLISH).values());
            all.addAll(table(l).values());
            return all;
        }).contains(text);
    }

    /** {@code language}'s file as keys to text; empty when there is no file. */
    static Map<String, String> table(JelloLanguage language) {
        return TABLES.computeIfAbsent(language, JelloText::load);
    }

    private static @Nullable JsonObject read(String name) {
        String path = FOLDER + name;
        try (InputStream in = JelloText.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            JsonElement json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return json.isJsonObject() ? json.getAsJsonObject() : null;
        } catch (IOException | RuntimeException exception) {
            Client.logger.warn("Could not read {}", path, exception);
            return null;
        }
    }

    private static Map<String, String> load(JelloLanguage language) {
        if (language != JelloLanguage.ENGLISH && !LanguagePacks.onClasspath(language)) {
            Map<String, String> pack = LanguagePacks.cachedWords(language);
            if (pack != null) {
                return pack;
            }
            if (language == language()) {
                // The language in use has no pack here yet: English until it arrives (dataChanged reads it again).
                LanguagePacks.request(language);
            }
            return Collections.emptyMap();
        }
        String path = FOLDER + language.tag() + ".json";
        try (InputStream in = JelloText.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                return Collections.emptyMap();
            }
            return parse(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException exception) {
            Client.logger.warn("Could not read the language file {}", path, exception);
            return Collections.emptyMap();
        }
    }

    /** A language file: one JSON object of keys to text. Anything that is not text is left out. */
    static Map<String, String> parse(Reader reader) {
        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
        Map<String, String> words = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                words.put(entry.getKey(), value.getAsString());
            }
        }
        return Collections.unmodifiableMap(words);
    }

    /** For tests: forget the files read and the choice. */
    static void reset(@Nullable String newChoice) {
        TABLES.clear();
        REVIEWS.clear();
        WHOLE.clear();
        choice = newChoice;
        showKeys = false;
    }

    /** For tests: {@code language}'s words without a file. */
    static void useTable(JelloLanguage language, Map<String, String> words) {
        TABLES.put(language, words);
    }

    /** For tests: {@code language}'s reviews without a status file. */
    static void useReviews(JelloLanguage language, Map<String, String> marks) {
        REVIEWS.put(language, marks);
    }
}
