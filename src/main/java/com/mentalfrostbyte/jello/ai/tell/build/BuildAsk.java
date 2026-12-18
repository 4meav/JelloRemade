package com.mentalfrostbyte.jello.ai.tell.build;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Which words go to Build a module rather than Tell Jello: a request that opens with "make a module…", "build me a
 * module that…", "create a new module to…"; and, in the Spotlight, the start of "Build a module" or "New module".
 */
public final class BuildAsk {
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:please\\s+)?(?:make|build|create|write|code)\\s+(?:me\\s+|us\\s+)?(?:a\\s+|an\\s+)?(?:new\\s+)?(?:jello\\s+)?"
                    + "(?:module|mod)[\\s:,-]+.*\\p{L}.*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final List<String> NAMES = List.of("build a module", "new module", "make a module", "create a module",
            "module builder");

    private BuildAsk() {
    }

    /** True for "make a module that eats when my health is low": words Build a module should take. */
    public static boolean isRequest(String text) {
        String words = text.strip().replaceAll("\\s+", " ");
        return REQUEST.matcher(words).matches();
    }

    /** True while {@code typed} spells out one of the builder's names (four letters at least), but not "module" alone. */
    public static boolean namesBuilder(String typed) {
        String words = typed.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (words.length() < 4) {
            return false;
        }
        for (String name : NAMES) {
            if (name.startsWith(words)) {
                return !"module".startsWith(words);
            }
        }
        return false;
    }
}
