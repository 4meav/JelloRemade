package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuickMoveLogicTest {
    private static QuickMoveLogic.SlotInfo chest(String key, int count) {
        return new QuickMoveLogic.SlotInfo(0, key, count, 64);
    }

    private static QuickMoveLogic.SlotInfo mine(String key, int count) {
        return new QuickMoveLogic.SlotInfo(1, key, count, 64);
    }

    private static QuickMoveLogic.SlotInfo empty(int side) {
        return new QuickMoveLogic.SlotInfo(side, null, 0, 64);
    }

    @Test
    void oneItemGoesOntoAStackWithRoomBeforeAnEmptySlot() {
        List<QuickMoveLogic.SlotInfo> slots = List.of(chest("stone", 10), empty(1), mine("dirt", 5), mine("stone", 64), mine("stone", 20));
        assertEquals(4, QuickMoveLogic.targetForOne(slots, 0));
        List<QuickMoveLogic.SlotInfo> full = List.of(chest("stone", 10), empty(1), mine("stone", 64));
        assertEquals(1, QuickMoveLogic.targetForOne(full, 0));
    }

    @Test
    void nothingMovesWithoutRoomOrFromALeftAloneSlot() {
        assertEquals(-1, QuickMoveLogic.targetForOne(List.of(chest("stone", 10), mine("dirt", 64)), 0));
        assertEquals(-1, QuickMoveLogic.targetForOne(List.of(new QuickMoveLogic.SlotInfo(-1, "stone", 1, 64), empty(1)), 0));
    }

    @Test
    void pullingTakesFromTheOtherSideOnlyAndNotIntoAFullStack() {
        List<QuickMoveLogic.SlotInfo> slots = List.of(mine("stone", 3), chest("stone", 1), chest("stone", 40), mine("stone", 9));
        assertEquals(2, QuickMoveLogic.sourceForOne(slots, 0));
        assertEquals(-1, QuickMoveLogic.sourceForOne(List.of(mine("stone", 64), chest("stone", 1)), 0));
    }

    @Test
    void allOfAKindStaysOnItsOwnSide() {
        List<QuickMoveLogic.SlotInfo> slots = List.of(mine("arrow", 3), chest("arrow", 5), mine("bow", 1), mine("arrow", 64), empty(1));
        assertEquals(List.of(3, 0), QuickMoveLogic.sameKind(slots, 3));
    }
}
