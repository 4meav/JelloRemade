package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The language fonts' pinned source and checks, and the variable-font maths the client instances them with. */
class LanguageFontsTest {
    @Test
    void eachLanguageGetsItsFont() {
        assertEquals(LanguageFonts.Pack.INTER, LanguageFonts.forLanguage(JelloLanguage.POLISH));
        assertEquals(LanguageFonts.Pack.INTER, LanguageFonts.forLanguage(JelloLanguage.RUSSIAN));
        assertEquals(LanguageFonts.Pack.NOTO_SANS_SC, LanguageFonts.forLanguage(JelloLanguage.CHINESE_SIMPLIFIED));
        assertEquals(LanguageFonts.Pack.NOTO_SANS_JP, LanguageFonts.forLanguage(JelloLanguage.JAPANESE));
        for (JelloLanguage latin : new JelloLanguage[]{JelloLanguage.ENGLISH, JelloLanguage.GERMAN, JelloLanguage.SPANISH,
                JelloLanguage.FRENCH, JelloLanguage.PORTUGUESE_BRAZIL}) {
            assertNull(LanguageFonts.forLanguage(latin), latin + " needs no download");
        }
    }

    @Test
    void downloadsComeFromThePinnedCommitWithBracketsEncoded() {
        if (System.getenv("JELLO_FONT_BASE_URL") != null) {
            return;
        }
        assertEquals("https://raw.githubusercontent.com/google/fonts/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/inter/Inter%5Bopsz,wght%5D.ttf",
                LanguageFonts.Pack.INTER.url());
        assertEquals("https://raw.githubusercontent.com/google/fonts/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/notosansjp/NotoSansJP%5Bwght%5D.ttf",
                LanguageFonts.Pack.NOTO_SANS_JP.url());
    }

    @Test
    void onlyTheExactFileIsUsed() {
        assertNull(LanguageFonts.verified(LanguageFonts.Pack.INTER, new byte[16]), "wrong size");
        assertNull(LanguageFonts.verified(LanguageFonts.Pack.INTER, new byte[876_576]), "right size, wrong SHA-256");
    }

    @Test
    void theCacheIsSharedWithTheLauncher() {
        if (System.getenv("JELLO_FONT_CACHE") != null) {
            return;
        }
        String path = LanguageFonts.cacheDir().toString().replace('\\', '/');
        assertTrue(path.endsWith("Jello/fonts"), path);
    }

    @Test
    void creditsListTheFontsBeforeTheirClosingLine() {
        String credits = LanguageFonts.withCredits("Libraries...\n \nThank you for using Jello <3\n ");
        assertTrue(credits.indexOf("Noto Sans JP: https://github.com/google/fonts/tree/") < credits.indexOf("Thank you for using Jello"), credits);
        assertTrue(credits.contains("SIL OPEN FONT LICENSE Version 1.1"), "the licence text itself");
        assertTrue(credits.contains("The Inter Project Authors") && credits.contains("Adobe"), "each copyright line");
    }

    @Test
    void avarMapsLikeFontTools() {
        // Noto Sans SC/JP's wght map
        double[] from = {-1.0, 0.0, 0.25, 0.3125, 0.375, 0.5, 0.75, 1.0};
        double[] to = {-1.0, 0.0, 0.16, 0.32, 0.39, 0.56, 0.78, 1.0};
        assertEquals(0.32, VariableFontInstance.piecewise(0.3125, from, to), 1e-9);
        assertEquals(0.16 + (0.32 - 0.16) * 0.5, VariableFontInstance.piecewise(0.28125, from, to), 1e-9);
        assertEquals(1.2, VariableFontInstance.piecewise(1.2, from, to), 1e-9);
        assertEquals(0.5, VariableFontInstance.piecewise(0.5, new double[0], new double[0]), 1e-9);
    }

    @Test
    void tuplesCountByTheirRegion() {
        double[] at = {0.5};
        assertEquals(0.5, VariableFontInstance.scalar(at, new double[]{1.0}, null, null), 1e-9);
        assertEquals(1.0, VariableFontInstance.scalar(at, new double[]{0.5}, null, null), 1e-9);
        assertEquals(0.0, VariableFontInstance.scalar(at, new double[]{-1.0}, null, null), 1e-9);
        assertEquals(0.0, VariableFontInstance.scalar(new double[]{0.0}, new double[]{1.0}, null, null), 1e-9);
        // intermediate region 0.25..0.75 peaking at 0.5, read at 0.625: halfway down
        assertEquals(0.5, VariableFontInstance.scalar(new double[]{0.625}, new double[]{0.5}, new double[]{0.25}, new double[]{0.75}), 1e-9);
        // a peak of 0 on an axis ignores that axis
        assertEquals(0.5, VariableFontInstance.scalar(new double[]{0.5, 0.9}, new double[]{1.0, 0.0}, null, null), 1e-9);
    }

    @Test
    void untouchedPointsFollowTheirNeighbours() {
        // One contour of four points; points 0 and 2 moved.
        int[] xs = {0, 50, 100, 150};
        double[] deltas = {10, 0, 20, 0};
        boolean[] touched = {true, false, true, false};
        VariableFontInstance.iup(xs, deltas, touched, 0, 3);
        assertArrayEquals(new double[]{10, 15, 20, 20}, deltas, 1e-9, "between: linear; outside both: the nearer one's delta");

        // A single touched point moves the whole contour with it.
        double[] single = {0, 7, 0};
        VariableFontInstance.iup(new int[]{1, 2, 3}, single, new boolean[]{false, true, false}, 0, 2);
        assertArrayEquals(new double[]{7, 7, 7}, single, 1e-9);
    }
}
