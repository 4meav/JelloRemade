package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LineBreaksTest {
    @Test
    void textWithoutCjkWrapsAsBefore() {
        for (String text : new String[]{"Go to what I look at", "a  b", " lead", "Einstellungen für Jello", "Настройки Jello"}) {
            assertArrayEquals(text.split(" "), LineBreaks.words(text));
        }
        assertEquals("Mine this", LineBreaks.join("Mine", "this"));
        assertEquals("word", LineBreaks.join("", "word"));
    }

    @Test
    void japaneseBreaksBetweenCharactersButNotBeforeClosingMarks() {
        assertArrayEquals(new String[]{"「設", "定」", "を", "開", "く。"}, LineBreaks.words("「設定」を開く。"));
        assertArrayEquals(new String[]{"ス", "キャ", "ン"}, LineBreaks.words("スキャン"));
        assertArrayEquals(new String[]{"Jello ", "AI ", "は", "動", "き", "ま", "す"}, LineBreaks.words("Jello AI は動きます"));
    }

    @Test
    void breaksBetweenFollowsTheSameRules() {
        assertTrue(LineBreaks.breaksBetween('設', '定'));
        assertTrue(LineBreaks.breaksBetween('n', 'を'));
        assertFalse(LineBreaks.breaksBetween('開', '。'));
        assertFalse(LineBreaks.breaksBetween('「', '設'));
        assertFalse(LineBreaks.breaksBetween('ス', 'ー'));
        assertFalse(LineBreaks.breaksBetween('a', 'b'));
    }

    @Test
    void joiningTheUnitsGivesTheTextBack() {
        for (String text : new String[]{"Jello AI は「Go to」で動きます。", "在 Atlas 中标记一个区域，然后开始。", "Jelloが設定を開く",
                "用 .fly <x> <z> 开始"}) {
            String line = "";
            for (String word : LineBreaks.words(text)) {
                line = LineBreaks.join(line, word);
            }
            assertEquals(text, line);
        }
    }
}
