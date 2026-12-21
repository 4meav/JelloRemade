package com.mentalfrostbyte.jello.i18n;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** b5-perf-startup: ids and slugs are made without a regex (and kept), the same as the regexes made them. */
class ModuleTextIdsTest {
    private static final String[] NAMES = {"KillAura", "Auto Jump", "ESP", "Jello Orbit", "  Fast  Place  ", "_x_",
            "Elytra+ Fly", "Mode 2", "", "-", "Ünïcödé Ñame", "İstanbul", "Zoom (Legit)", "a\uD83D\uDE00b", "Z_z__9",
            "CPS/Counter", "Tab GUI", "X-Ray", "100% Speed!", "\t\n"};

    @Test
    void idsAndSlugsMatchTheRegexes() {
        Random random = new Random(7);
        String alphabet = "aZ09 _-.()+/!éÜİı\u0130\uD83D\uDE00\t";
        for (int n = 0; n < 5000; n++) {
            StringBuilder name = new StringBuilder();
            int length = random.nextInt(12);
            for (int i = 0; i < length; i++) {
                name.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            check(name.toString());
        }
        for (String name : NAMES) {
            check(name);
        }
    }

    @Test
    void anIdIsKept() {
        assertSame(ModuleText.id("Kill Aura"), ModuleText.id("Kill Aura"));
        assertSame(ModuleText.slug("Kill Aura"), ModuleText.slug("Kill Aura"));
    }

    private static void check(String name) {
        assertEquals(oldId(name), ModuleText.makeId(name), name);
        assertEquals(oldSlug(name), ModuleText.makeSlug(name), name);
        assertEquals(oldId(name), ModuleText.id(name), name);
        assertEquals(oldSlug(name), ModuleText.slug(name), name);
    }

    private static String oldId(String englishName) {
        return englishName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String oldSlug(String englishName) {
        String slug = englishName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        int start = 0;
        int end = slug.length();
        while (start < end && slug.charAt(start) == '_') {
            start++;
        }
        while (end > start && slug.charAt(end - 1) == '_') {
            end--;
        }
        return slug.substring(start, end);
    }
}
