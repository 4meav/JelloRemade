package com.mentalfrostbyte.jello.managers;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every Jello screen {@link GuiManager} opens by name exists (Classic mode's ClickGUI was never ported). A wrong name
 * only shows as an empty placeholder screen in the game, as the Schematics screen did in client 5.2.1.
 */
class ReplacementScreensTest {
    private static final Path ROOT = Path.of("src/main/java");
    private static final Pattern PUT = Pattern.compile("replacementScreens\\.put\\([\\w.]+\\.class, (?:(\\w+) \\+ )?(\"[\\w.]+\"|\\w+)\\)");
    private static final Pattern CONSTANT = Pattern.compile("String (\\w+) = (?:(\\w+) \\+ )?\"([\\w.]+)\";");

    @Test
    void everyRegisteredScreenExists() throws IOException {
        String source = Files.readString(ROOT.resolve("com/mentalfrostbyte/jello/managers/GuiManager.java"));
        java.util.Map<String, String> constants = new java.util.HashMap<>();
        Matcher c = CONSTANT.matcher(source);
        while (c.find()) {
            constants.put(c.group(1), (c.group(2) == null ? "" : constants.get(c.group(2))) + c.group(3));
        }
        List<String> missing = new ArrayList<>();
        int seen = 0;
        Matcher put = PUT.matcher(source.substring(0, source.indexOf("void useClassic()")));
        while (put.find()) {
            String last = put.group(2);
            String name = (put.group(1) == null ? "" : constants.get(put.group(1)))
                    + (last.startsWith("\"") ? last.substring(1, last.length() - 1) : constants.get(last));
            seen++;
            if (!Files.exists(ROOT.resolve(name.replace('.', '/') + ".java"))) {
                missing.add(name);
            }
        }
        assertTrue(seen > 10, "found only " + seen + " registered screens: has the registration changed?");
        assertEquals(List.of(), missing);
    }
}
