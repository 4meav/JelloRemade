package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class B5ScreensLogicTest {
    @Test
    void recapNumbersReadAsTheBoard() {
        assertEquals("0.0 s", RecapText.ago(0));
        assertEquals("1.2 s", RecapText.ago(24));
        assertEquals("6.1 s", RecapText.ago(122));
        assertEquals("14:22", RecapText.alive(862 * 20));
        assertEquals("0:07", RecapText.alive(140));
        assertEquals("1:02:03", RecapText.alive(3723 * 20));
        assertEquals("−7", RecapText.damage(7.0F));
        assertEquals("−4.5", RecapText.damage(4.5F));
        assertEquals("−6.7", RecapText.damage(6.6666F));
        assertEquals("812 · 64 · −1204 · Overworld", RecapText.place(812, 64, -1204, "Overworld"));
        assertEquals("812 64 -1204", RecapText.copied(812, 64, -1204));
    }

    @Test
    void recapLines() {
        assertEquals("RiverKite · Netherite Sword · critical",
                RecapText.hit("RiverKite", "Netherite Sword", null, null, true));
        assertEquals("RiverKite · Netherite Sword", RecapText.hit("RiverKite", "Netherite Sword", null, null, false));
        assertEquals("Arrow from Blaze_77", RecapText.hit("Blaze_77", null, "Arrow", null, false));
        assertEquals("Arrow", RecapText.hit(null, null, "Arrow", null, false));
        assertEquals("Fell 11 blocks", RecapText.hit(null, null, null, "Fell 11 blocks", false));
        assertEquals("Zombie", RecapText.hit("Zombie", null, null, null, false));
        assertEquals("with a Netherite Sword · Sharpness V · from 2.9 blocks",
                RecapText.killedWith("Netherite Sword", "Sharpness V", 2.94F));
        assertEquals("with an Iron Axe · from 3 blocks", RecapText.killedWith("Iron Axe", null, 3.0F));
        assertEquals("from 12.5 blocks", RecapText.killedWith(null, null, 12.5F));
        assertEquals("", RecapText.killedWith(null, "Sharpness V", -1.0F));
    }

    @Test
    void armourLeftAveragesThePieces() {
        assertNull(RecapText.armourLeft(new float[0]));
        assertEquals(41, RecapText.armourLeft(new float[]{0.32F, 0.5F}));
        assertEquals(100, RecapText.armourLeft(new float[]{1.0F, 1.0F, 1.0F, 1.0F}));
        assertEquals("41%", RecapText.percent(41));
        assertEquals("—", RecapText.percent(null));
    }

    @Test
    void tradeSearchMatchesEveryWord() {
        assertTrue(TradeText.matches("mending", "Mending Enchanted Book"));
        assertTrue(TradeText.matches("mend", "Mending"));
        assertTrue(TradeText.matches("  prot IV ", "Protection IV Enchanted Book"));
        assertFalse(TradeText.matches("prot 4", "Protection IV"));
        assertFalse(TradeText.matches("", "Mending"));
        assertFalse(TradeText.matches("mending", "Unbreaking III"));
    }

    @Test
    void tradeLinesReadAsTheBoard() {
        assertEquals("9 emeralds and a book", TradeText.cost(TradeText.part(9, "Emerald", true), TradeText.part(1, "Book", false)));
        assertEquals("1 emerald", TradeText.cost(TradeText.part(1, "Emerald", true), null));
        assertEquals("24 paper", TradeText.part(24, "Paper", false));
        assertEquals("an iron ingot", TradeText.part(1, "Iron Ingot", false));
        assertEquals("140 m", TradeText.distance(140.2));
        assertEquals("58 m", TradeText.distance(57.6));
        assertEquals("1.2 km", TradeText.distance(1204.0));
        assertEquals("Librarian · town hall · 140 m", TradeText.where("Librarian", "town hall", "140 m", null));
        assertEquals("Librarian · 58 m · seen 2 days ago", TradeText.where("Librarian", null, "58 m", TradeText.age(2L * 86_400_000L + 5L)));
        assertNull(TradeText.age(3_600_000L));
        assertEquals("seen 1 day ago", TradeText.age(86_400_000L));
    }

    @Test
    void menuRingMatchesTheBoard() {
        // seven actions: top, then every 45° clockwise, the bottom left free for the name card
        double[] board = {-90, -45, 0, 45, 135, 180, -135};
        for (int i = 0; i < 7; i++) {
            assertEquals(board[i], MenuRing.angle(i, 7), 1.0E-9);
        }
        assertEquals(-90.0, MenuRing.angle(0, 9), 1.0E-9);
        assertEquals(-56.25, MenuRing.angle(1, 9), 1.0E-9);
        assertEquals(-90.0, MenuRing.angle(0, 1), 1.0E-9);
    }

    @Test
    void menuRingPicksByDirection() {
        assertEquals(0, MenuRing.pick(0, -100, 7, 20));
        assertEquals(2, MenuRing.pick(100, 5, 7, 20));
        assertEquals(5, MenuRing.pick(-100, 0, 7, 20));
        assertEquals(-1, MenuRing.pick(3, -4, 7, 20));
        assertEquals(-1, MenuRing.pick(0, 100, 7, 20));
        assertEquals(-1, MenuRing.pick(0, -100, 0, 20));
    }
}
