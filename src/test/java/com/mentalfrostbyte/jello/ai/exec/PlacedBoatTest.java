package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.exec.PlacedBoat.Afloat;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Only a boat that wasn't there before the click is Jello AI's: it breaks and takes that one. */
class PlacedBoatTest {
    private static final Afloat THEIRS = new Afloat(7, 10.5, 62.9, 4.5, true);

    @Test
    void neverTakesABoatThatWasThereBefore() {
        IntSet before = new IntOpenHashSet(new int[]{7});
        assertEquals(-1, PlacedBoat.find(before, List.of(THEIRS), 10.5, 62.9, 4.5), "the click did nothing");
        assertEquals(9, PlacedBoat.find(before, List.of(THEIRS, new Afloat(9, 11.6, 62.9, 4.5, true)), 10.5, 62.9, 4.5));
    }

    @Test
    void takesTheNewBoatAtTheSpot() {
        IntSet none = new IntOpenHashSet();
        assertEquals(9, PlacedBoat.find(none, List.of(new Afloat(9, 10.6, 62.8, 4.4, true)), 10.5, 62.9, 4.5));
        assertEquals(-1, PlacedBoat.find(none, List.of(new Afloat(9, 10.6, 62.8, 4.4, false)), 10.5, 62.9, 4.5), "somebody sits in it");
        assertEquals(-1, PlacedBoat.find(none, List.of(new Afloat(9, 13.5, 62.9, 4.5, true)), 10.5, 62.9, 4.5), "not at the spot");
    }

    @Test
    void aBoatInTheWayTakesTheSpot() {
        assertTrue(PlacedBoat.taken(List.of(THEIRS), 11.5, 62.9, 5.5));
        assertFalse(PlacedBoat.taken(List.of(THEIRS), 10.5, 62.9, 6.1), "beside it there is room");
        assertFalse(PlacedBoat.taken(List.of(THEIRS), 10.5, 70, 4.5), "far above");
        assertFalse(PlacedBoat.taken(List.of(), 10.5, 62.9, 4.5));
    }
}
