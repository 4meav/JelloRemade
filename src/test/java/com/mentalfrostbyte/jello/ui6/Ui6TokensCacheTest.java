package com.mentalfrostbyte.jello.ui6;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The parsed-value caches of {@link Ui6Tokens} answer exactly as a fresh read: same values, and each call's own fallback. */
class Ui6TokensCacheTest {

    @Test
    void aMissingPathTakesEachCallsFallback() {
        for (int i = 0; i < 3; i++) {
            assertEquals(1.0F, Ui6Tokens.number("nope.missing", 1.0F));
            assertEquals(2.0F, Ui6Tokens.number("nope.missing", 2.0F));
            assertEquals(0x11223344, Ui6Tokens.color("nope.missing", 0x11223344));
            assertEquals(0x55667788, Ui6Tokens.color("nope.missing", 0x55667788));
            assertEquals("a", Ui6Tokens.string("nope.missing", "a"));
            assertEquals("b", Ui6Tokens.string("nope.missing", "b"));
            assertEquals(3.0F, Ui6Tokens.hudNumber("nope", 3.0F));
            assertEquals(4.0F, Ui6Tokens.hudNumber("nope", 4.0F));
        }
    }

    @Test
    void aValueThatIsNotANumberOrColourFallsBackEveryTime() {
        // hud.coords.format is "{x} {y} {z}": not a number and not a colour
        for (int i = 0; i < 3; i++) {
            assertEquals(5.0F, Ui6Tokens.number("hud.coords.format", 5.0F));
            assertEquals(6.0F, Ui6Tokens.number("hud.coords.format", 6.0F));
            assertEquals(0x01020304, Ui6Tokens.color("hud.coords.format", 0x01020304));
            assertEquals(7.0F, Ui6Tokens.hudNumber("coords.format", 7.0F));
            assertEquals("{x} {y} {z}", Ui6Tokens.string("hud.coords.format", "-"));
        }
    }

    @Test
    void cachedReadsMatchTheFile() {
        for (int i = 0; i < 3; i++) {
            assertEquals(170.0F, Ui6Tokens.number("hud.watermark.width", 0.0F));
            assertEquals(170.0F, Ui6Tokens.hudNumber("watermark.width", 0.0F));
            assertEquals(Ui6Color.parse("#FEFEFECC"), Ui6Tokens.color("hud.coords.color", 0));
            assertEquals(Ui6Color.parse("#FEFEFECC"), Ui6Tokens.hudColor("coords.color", 0));
            assertEquals(34.0F, Ui6Tokens.size("toggleWidth"));
            assertEquals(Ui6Tokens.color("color.accent", 0), Ui6Tokens.color("accent"));
            assertEquals(Ui6Tokens.number("radius.card", 0.0F), Ui6Tokens.radius("card"));
        }
        Ui6Tokens.reload();
        assertEquals(170.0F, Ui6Tokens.hudNumber("watermark.width", 0.0F));
        assertEquals(34.0F, Ui6Tokens.size("toggleWidth"));
    }
}
