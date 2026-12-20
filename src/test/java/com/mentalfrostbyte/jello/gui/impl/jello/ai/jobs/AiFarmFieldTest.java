package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Finding the fields in a farm's box (boards f02 and f06). */
class AiFarmFieldTest {
    /** Rows of '#' farmland, 'c' a crop on something else and '.' neither. */
    private static List<AiFarmField.Field> fields(String... rows) {
        int w = rows[0].length();
        byte[] cells = new byte[w * rows.length];
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < w; x++) {
                char at = rows[z].charAt(x);
                cells[x + z * w] = at == '#' ? AiFarmField.SOIL : at == 'c' ? AiFarmField.CROP : 0;
            }
        }

        return AiFarmField.fields(cells, w, rows.length, 100, -50);
    }

    @Test
    void rowsBesideAWaterChannelAreOneField() {
        assertEquals(List.of(new AiFarmField.Field(101, -50, 105, -49)),
                fields(".##.##.", ".##.##."));
    }

    @Test
    void fieldsApartAreTwoBiggestFirst() {
        assertEquals(List.of(new AiFarmField.Field(105, -50, 108, -49), new AiFarmField.Field(100, -50, 101, -49)),
                fields("##...####", "##...####"));
    }

    @Test
    void aFewCropsAloneAreNoField() {
        assertEquals(List.of(), fields("c.c......"));
        assertEquals(List.of(new AiFarmField.Field(100, -50, 103, -50)), fields("cccc....."));
        assertEquals(List.of(new AiFarmField.Field(102, -50, 102, -50)), fields("..#......"));
    }
}
