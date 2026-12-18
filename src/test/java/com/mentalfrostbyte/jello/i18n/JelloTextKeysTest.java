package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The language files against the code. Every {@code JelloText.t("key", "English"...)} with written-out text is read
 * from {@code src/main/java}.
 * <ul>
 *   <li>Fails when one key has two different English texts (one of the two places would show the other's words).</li>
 *   <li>Fails when a language file is not a JSON object of text, or a translation lacks an argument its English has.</li>
 *   <li>Fails when a status file ({@code status/<tag>.json}, the reviews) names a key English lacks, or a review has no
 *   hash yet: {@code JELLO_I18N_WRITE=1} stamps the hash of today's English on reviews added as {@code "key": ""}.</li>
 *   <li>Reports keys missing from {@code en.json} or whose English changed; with {@code JELLO_I18N_WRITE=1} in the
 *   environment it writes {@code en.json} from the code instead ({@code JELLO_I18N_WRITE=1 gradlew test --tests
 *   *JelloTextKeysTest}). Run that after merging lanes, before a release.</li>
 * </ul>
 */
class JelloTextKeysTest {
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path FILES = Path.of("src/main/resources/assets/sigma/i18n");
    /** {@code JelloText.t(} then the key literal, a comma and the English: one or more literals joined with {@code +}. */
    private static final Pattern CALL = Pattern.compile(
            "JelloText\\.t\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*,\\s*(\"(?:[^\"\\\\]|\\\\.)*\"(?:\\s*\\+\\s*\"(?:[^\"\\\\]|\\\\.)*\")*)\\s*[,)]");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LITERAL =Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern ARGUMENT = Pattern.compile("\\{(\\d+)}");

    @Test
    void englishFileMatchesTheCode() throws IOException {
        Map<String, String> code = new TreeMap<>();
        List<String> conflicts = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                // Javadoc examples are not keys.
                String source = BLOCK_COMMENT.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll(" ");
                Matcher call = CALL.matcher(source);
                while (call.find()) {
                    String key = unescape(call.group(1));
                    StringBuilder english = new StringBuilder();
                    Matcher literal = LITERAL.matcher(call.group(2));
                    while (literal.find()) {
                        english.append(unescape(literal.group(1)));
                    }
                    String previous = code.putIfAbsent(key, english.toString());
                    if (previous != null && !previous.contentEquals(english)) {
                        conflicts.add(key + ": \"" + previous + "\" and \"" + english + "\" (" + SOURCES.relativize(file) + ")");
                    }
                }
            }
        }
        assertTrue(conflicts.isEmpty(), "Keys with two English texts:\n" + String.join("\n", conflicts));

        Path english = FILES.resolve("en.json");
        if ("1".equals(System.getenv("JELLO_I18N_WRITE"))) {
            JsonObject out = new JsonObject();
            code.forEach(out::addProperty);
            Files.createDirectories(FILES);
            Files.writeString(english, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out) + "\n",
                    StandardCharsets.UTF_8);
            System.out.println("en.json written: " + code.size() + " keys");
            return;
        }
        Map<String, String> file = read(english);
        TreeSet<String> missing = new TreeSet<>(code.keySet());
        missing.removeAll(file.keySet());
        List<String> changed = new ArrayList<>();
        for (Map.Entry<String, String> entry : code.entrySet()) {
            String saved = file.get(entry.getKey());
            if (saved != null && !saved.equals(entry.getValue())) {
                changed.add(entry.getKey());
            }
        }
        if (!missing.isEmpty() || !changed.isEmpty()) {
            System.out.println("en.json is behind the code: " + missing.size() + " keys missing " + missing + ", " + changed.size()
                    + " changed " + changed + ". Run JELLO_I18N_WRITE=1 gradlew test --tests *JelloTextKeysTest");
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
