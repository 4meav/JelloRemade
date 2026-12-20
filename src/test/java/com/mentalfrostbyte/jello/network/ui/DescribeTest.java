package com.mentalfrostbyte.jello.network.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

/** A friend's "last seen" line: only its first letter is made small, so a date keeps its month's capital. */
class DescribeTest {
    @Test
    void aDateKeepsItsCapitals() {
        ZonedDateTime then = ZonedDateTime.now(ZoneId.systemDefault()).minusDays(40);
        assertEquals("Last seen " + JelloNumbers.date(then), Describe.lastSeen(then.toInstant().toEpochMilli()));
    }

    @Test
    void wordsStartSmallInsideTheLine() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        assertEquals("yesterday", Describe.dayInText(now.minusDays(1).toInstant().toEpochMilli()));
        assertEquals("3 days ago", Describe.dayInText(now.minusDays(3).toInstant().toEpochMilli()));
    }
}
