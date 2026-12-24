package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The words of the Schematics screen's file list. */
class AiSchematicsScreenTest {
    @Test
    void saysWhichDay() {
        LocalDate today = LocalDate.of(2026, 3, 1);
        long noon = today.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
        assertEquals("today", AiSchematicsScreen.day(noon, today, ZoneOffset.UTC));
        assertEquals("yesterday", AiSchematicsScreen.day(noon - 24 * 3600_000L, today, ZoneOffset.UTC));
    }

    @Test
    void namesDesigns() {
        assertEquals("Oak cabin 2", AiSchematicsScreen.name("designs/oak-cabin-2.schem", "oak-cabin-2"));
        assertEquals("my-house", AiSchematicsScreen.name("my-house.nbt", "my-house"));
    }

    @Test
    void saysHowBig() {
        assertEquals("512 B", AiSchematicsScreen.size(512));
        assertEquals("3 KB", AiSchematicsScreen.size(3500));
        assertEquals("1.5 MB", AiSchematicsScreen.size(1572864));
    }
}
