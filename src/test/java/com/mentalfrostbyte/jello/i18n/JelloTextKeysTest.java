package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.network.proxy.ProxyFailure;
import com.mentalfrostbyte.jello.network.proxy.ProxyType;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The language files against the code. Every {@code JelloText.t("key", "English"...)} with written-out text is read
 * from {@code src/main/java}.
 * <ul>
 *   <li>Fails when one key has two different English texts (one of the two places would show the other's words).</li>
 *   <li>Fails when a language file is not a JSON object of text, or a translation lacks an argument its English has.</li>
 *   <li>Fails when a status file ({@code status/<tag>.json}, the reviews) names a key English lacks, or a review has no
 *   hash yet: {@code JELLO_I18N_WRITE=1} stamps the hash of today's English on reviews added as {@code "key": ""}.</li>
 *   <li>Reports keys missing from {@code en.json} or whose English changed; with {@code JELLO_I18N_WRITE=1} in the
 *   environment it adds and updates them instead ({@code JELLO_I18N_WRITE=1 gradlew test --rerun --tests
 *   *JelloTextKeysTest}; without {@code --rerun} Gradle skips it when the same check has just run). Run that after
 *   merging lanes, before a release. It never removes a key: many are built at run
 *   time (the modules' words, see {@link ModuleTextKeysTest}; {@code "wardrobe.item." + id}) and can't be read here.
 *   Keys that nothing seems to use are listed. The report is in {@code build/reports/jello-i18n-keys.txt}.</li>
 * </ul>
 */
class JelloTextKeysTest {
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path FILES = Path.of("src/main/resources/assets/sigma/i18n");
    /** What writing did, or what is behind: for whoever runs the test, as Gradle doesn't print a passing test's output. */
    private static final Path REPORT = Path.of("build/reports/jello-i18n-keys.txt");
    /** A string literal; its text is the group. Unrolled: {@code (a|b)*} overflows Java's stack on a long one. */
    private static final String QUOTED = "\"([^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+)\"";
    /**
     * {@code JelloText.t(}, or a helper's {@code t(} that hands on to it ({@code AiWords.t}, a static import), then the
     * key literal, a comma and the English: one or more literals joined with {@code +}.
     */
    private static final Pattern CALL = Pattern.compile(
            "(?<![\\w.])(?:[A-Za-z_]\\w*\\.)*t\\(\\s*" + QUOTED + "\\s*,\\s*(" + QUOTED + "(?:\\s*\\+\\s*" + QUOTED + ")*)\\s*[,)]");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LITERAL = Pattern.compile(QUOTED);
    private static final Pattern ARGUMENT = Pattern.compile("\\{(\\d+)}");

    @Test
    void englishFileMatchesTheCode() throws IOException {
        Code code = scan(SOURCES);
        assertTrue(code.conflicts().isEmpty(), "Keys with two English texts:\n" + String.join("\n", code.conflicts()));

        Path english = FILES.resolve("en.json");
        if ("1".equals(System.getenv("JELLO_I18N_WRITE"))) {
            report("en.json written: ", write(english, code));
            return;
        }
        Changes behind = compare(read(english), code);
        boolean inStep = behind.added().isEmpty() && behind.changed().isEmpty();
        report(inStep ? "en.json is in step with the code: "
                : "en.json is behind the code (run JELLO_I18N_WRITE=1 gradlew test --rerun --tests *JelloTextKeysTest): ", behind);
    }

    /**
     * On a copy of {@code en.json}: writing adds and updates, and every other key stays. The first writer made the file
     * from the {@code JelloText.t} literals alone, and so dropped the 4920 keys it can't read there.
     */
    @Test
    void writingNeverDropsAKey(@TempDir Path folder) throws IOException {
        Code code = scan(SOURCES);
        Map<String, String> before = new TreeMap<>(read(FILES.resolve("en.json")));
        String gone = "settings.developer.keys";
        String helper = "ai.action.allow";
        String unused = "zz.old_screen.title";
        assertTrue(before.containsKey(gone) && before.containsKey(helper), "the test's own keys are in en.json");
        before.remove(gone);
        before.put(helper, "Words from an older version");
        before.put(unused, "A screen that was removed");
        Path copy = folder.resolve("en.json");
        Files.writeString(copy, json(before), StandardCharsets.UTF_8);

        Changes changes = write(copy, code);

        Map<String, String> after = read(copy);
        TreeSet<String> dropped = new TreeSet<>(before.keySet());
        dropped.removeAll(after.keySet());
        assertTrue(dropped.isEmpty(), "dropped " + dropped);
        assertEquals(code.english().get(gone), after.get(gone), "a key the file lacked is added");
        assertTrue(changes.added().contains(gone));
        assertEquals(code.english().get(helper), after.get(helper), "a key read through AiWords.t is updated");
        assertTrue(changes.changed().contains(helper));
        assertEquals("A screen that was removed", after.get(unused), "an unused key stays");
        assertTrue(changes.unused().contains(unused), "and is listed");
        for (String built : List.of("module.minimap.description", "wardrobe.category.capes", "ai.mine.pick.iron", "proxy.fail.refused.ping")) {
            assertEquals(before.get(built), after.get(built), "a key built at run time stays");
            assertFalse(changes.unused().contains(built), built + " is used");
        }

        String written = Files.readString(copy, StandardCharsets.UTF_8);
        Changes again = write(copy, code);
        assertTrue(again.added().isEmpty() && again.changed().isEmpty());
        assertEquals(written, Files.readString(copy, StandardCharsets.UTF_8), "writing again changes nothing");
    }

    /** A proxy's failures name their keys in fields, where the writer can't read them, so they are checked here. */
    @Test
    void proxyFailuresAreInTheEnglishFile() throws IOException {
        Map<String, String> english = read(FILES.resolve("en.json"));
        for (ProxyFailure failure : ProxyFailure.values()) {
            JelloText.setShowKeys(true);
            String key = failure.title(ProxyType.SOCKS5);
            JelloText.setShowKeys(false);
            assertTrue(english.containsKey(key) && english.containsKey(key + ".ping"), key + " and its .ping are in en.json");
            assertEquals(failure.title(ProxyType.SOCKS5), JelloText.format(english.get(key), "SOCKS5"), key);
            assertEquals(failure.pingLabel(ProxyType.SOCKS5), JelloText.format(english.get("proxy.ping.label"),
                    JelloText.format(english.get(key + ".ping"), "SOCKS5")), key + ".ping");
        }
    }

    @Test
    void translationsKeepTheirArguments() throws IOException {
        Map<String, String> english = read(FILES.resolve("en.json"));
        for (JelloLanguage language : JelloLanguage.values()) {
            Path path = FILES.resolve(language.tag() + ".json");
            if (language == JelloLanguage.ENGLISH || !Files.exists(path)) {
                continue;
            }
            for (Map.Entry<String, String> entry : read(path).entrySet()) {
                String source = english.get(entry.getKey());
                if (source != null) {
                    assertEquals(arguments(source), arguments(entry.getValue()),
                            language.tag() + ".json, " + entry.getKey() + ": the same {n} arguments as in English");
                }
            }
        }
    }

    @Test
    void reviewsNameEnglishKeysAndCarryTheirHash() throws IOException {
        Map<String, String> english = read(FILES.resolve("en.json"));
        boolean write = "1".equals(System.getenv("JELLO_I18N_WRITE"));
        List<String> problems = new ArrayList<>();
        for (JelloLanguage language : JelloLanguage.values()) {
            Path path = FILES.resolve("status").resolve(language.tag() + ".json");
            if (language == JelloLanguage.ENGLISH || !Files.exists(path)) {
                continue;
            }
            JsonObject status = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> marks = new TreeMap<>(JelloText.reviews(status));
            Map<String, String> stamped = new TreeMap<>(marks);
            for (Map.Entry<String, String> mark : marks.entrySet()) {
                String text = english.get(mark.getKey());
                if (text == null) {
                    problems.add(language.tag() + ": " + mark.getKey() + " is not a key of en.json");
                } else if (mark.getValue().isEmpty()) {
                    if (write) {
                        stamped.put(mark.getKey(), JelloText.englishHash(text));
                    } else {
                        problems.add(language.tag() + ": " + mark.getKey() + " has no hash yet (JELLO_I18N_WRITE=1 stamps it)");
                    }
                }
            }
            if (write && !stamped.equals(marks)) {
                JsonObject reviewed = new JsonObject();
                stamped.forEach(reviewed::addProperty);
                JsonObject out = new JsonObject();
                out.add("reviewed", reviewed);
                Files.writeString(path, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out) + "\n", StandardCharsets.UTF_8);
            }
        }
        assertTrue(problems.isEmpty(), "Reviews:\n" + String.join("\n", problems));
    }

    /** The code's words ({@code key} to English), keys with two English texts, and every string literal in it. */
    private record Code(Map<String, String> english, List<String> conflicts, Set<String> literals) {
    }

    /** Keys added to the file, keys whose English was updated, and keys of the file that nothing seems to use. */
    private record Changes(List<String> added, List<String> changed, List<String> unused) {
    }

    private static Code scan(Path sources) throws IOException {
        Code code = new Code(new TreeMap<>(), new ArrayList<>(), new TreeSet<>());
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                // Javadoc examples are not keys.
                String source = BLOCK_COMMENT.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll(" ");
                Matcher any = LITERAL.matcher(source);
                while (any.find()) {
                    code.literals().add(any.group(1));
                }
                Matcher call = CALL.matcher(source);
                while (call.find()) {
                    String key = unescape(call.group(1));
                    StringBuilder english = new StringBuilder();
                    Matcher literal = LITERAL.matcher(call.group(2));
                    while (literal.find()) {
                        english.append(unescape(literal.group(1)));
                    }
                    String previous = code.english().putIfAbsent(key, english.toString());
                    if (previous != null && !previous.contentEquals(english)) {
                        code.conflicts().add(key + ": \"" + previous + "\" and \"" + english + "\" (" + sources.relativize(file) + ")");
                    }
                }
            }
        }
        return code;
    }

    private static Changes compare(Map<String, String> file, Code code) {
        Changes changes = new Changes(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        code.english().forEach((key, english) -> {
            String saved = file.get(key);
            if (saved == null) {
                changes.added().add(key);
            } else if (!saved.equals(english)) {
                changes.changed().add(key);
            }
        });
        for (String key : file.keySet()) {
            if (!code.english().containsKey(key) && !code.literals().contains(key) && !built(key, code.literals())) {
                changes.unused().add(key);
            }
        }
        return changes;
    }

    /**
     * Whether {@code key} may be built at run time: a module's word, one behind a literal such as {@code "wardrobe.item."},
     * or a written key with a written end ({@code this.key + ".ping"}).
     */
    private static boolean built(String key, Set<String> literals) {
        int end = key.lastIndexOf('.');
        if (key.startsWith("module.") || end > 0 && literals.contains(key.substring(0, end)) && literals.contains(key.substring(end))) {
            return true;
        }
        for (int dot = key.lastIndexOf('.'); dot > key.indexOf('.'); dot = key.lastIndexOf('.', dot - 1)) {
            if (literals.contains(key.substring(0, dot + 1))) {
                return true;
            }
        }
        return false;
    }

    /** Adds the code's new keys to {@code english} and updates those whose words changed; every other key stays. */
    private static Changes write(Path english, Code code) throws IOException {
        Map<String, String> file = new TreeMap<>(read(english));
        Changes changes = compare(file, code);
        if (!changes.added().isEmpty() || !changes.changed().isEmpty()) {
            boolean crlf = Files.exists(english) && Files.readString(english, StandardCharsets.UTF_8).contains("\r\n");
            file.putAll(code.english());
            Files.createDirectories(english.toAbsolutePath().getParent());
            Files.writeString(english, crlf ? json(file).replace("\n", "\r\n") : json(file), StandardCharsets.UTF_8);
        }
        return changes;
    }

    private static String json(Map<String, String> words) {
        JsonObject out = new JsonObject();
        new TreeMap<>(words).forEach(out::addProperty);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out) + "\n";
    }

    private static void report(String what, Changes changes) throws IOException {
        String text = what + changes.added().size() + " keys to add or added " + changes.added() + ", " + changes.changed().size()
                + " with new English, to translate again " + changes.changed() + ", " + changes.unused().size()
                + " kept that nothing seems to use " + changes.unused();
        System.out.println(text);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, text.replace(", ", ",\n") + "\n", StandardCharsets.UTF_8);
    }

    private static Map<String, String> read(Path path) throws IOException {
        if (!Files.exists(path)) {
            return Map.of();
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JelloText.parse(reader);
        }
    }

    private static TreeSet<String> arguments(String text) {
        TreeSet<String> found = new TreeSet<>();
        Matcher matcher = ARGUMENT.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    /** Java's escapes in a string literal: quotes, backslashes, \n, \t and unicode escapes. */
    private static String unescape(String literal) {
        StringBuilder out = new StringBuilder(literal.length());
        for (int i = 0; i < literal.length(); i++) {
            char c = literal.charAt(i);
            if (c != '\\' || i + 1 >= literal.length()) {
                out.append(c);
                continue;
            }
            char next = literal.charAt(++i);
            switch (next) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'u' -> {
                    int end = i + 1;
                    while (end < literal.length() && literal.charAt(end) == 'u') {
                        end++;
                    }
                    out.append((char) Integer.parseInt(literal.substring(end, end + 4), 16));
                    i = end + 3;
                }
                default -> out.append(next);
            }
        }
        return out.toString();
    }
}
