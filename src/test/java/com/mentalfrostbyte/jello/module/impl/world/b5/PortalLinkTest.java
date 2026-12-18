package com.mentalfrostbyte.jello.module.impl.world.b5;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalLinkTest {
    @Test
    void theExitIsYourPositionScaledByEight() {
        assertEquals(new BlockPos(808, 70, -1200), PortalLink.exit(101.0, 70.0, -150.0, false));
        assertEquals(new BlockPos(12, 64, -19), PortalLink.exit(100.0, 64.0, -150.0, true));
        assertEquals(new BlockPos(-1, 64, -1), PortalLink.exit(-0.5, 64.0, -0.5, true));
    }

    @Test
    void theGameSearchesASquare() {
        BlockPos exit = new BlockPos(0, 64, 0);
        assertTrue(PortalLink.inSquare(exit, 128, new BlockPos(128, 0, -128)));
        assertFalse(PortalLink.inSquare(exit, 128, new BlockPos(129, 64, 0)));
        assertTrue(PortalLink.inSquare(exit, 16, new BlockPos(16, 200, 16)));
    }

    @Test
    void theNearestPortalInTheSquareCatchesYou() {
        BlockPos exit = new BlockPos(808, 70, -1200);
        PortalLink.Known home = new PortalLink.Known("Home gate", new BlockPos(812, 71, -1197));
        PortalLink.Known farther = new PortalLink.Known("Farm", new BlockPos(860, 70, -1150));
        PortalLink.Known outside = new PortalLink.Known("Old", new BlockPos(650, 64, -1060));
        PortalLink.Link link = PortalLink.link(exit, false, List.of(farther, outside, home));
        assertEquals(home, link.catches());
        assertEquals(5, link.blocksOff(home));
        assertEquals(List.of(outside), link.outside());
        assertEquals(128, link.radius());
        assertEquals(3, link.inArea());
    }

    @Test
    void theLowerPortalWinsATie() {
        BlockPos exit = new BlockPos(0, 64, 0);
        PortalLink.Known up = new PortalLink.Known("Up", new BlockPos(0, 74, 0));
        PortalLink.Known down = new PortalLink.Known("Down", new BlockPos(0, 54, 0));
        assertEquals(down, PortalLink.link(exit, false, List.of(up, down)).catches());
    }

    @Test
    void goingToTheNetherSearchesOnlySixteenBlocks() {
        BlockPos exit = new BlockPos(100, 64, 100);
        PortalLink.Known near = new PortalLink.Known("Near", new BlockPos(117, 64, 100));
        PortalLink.Link link = PortalLink.link(exit, true, List.of(near));
        assertNull(link.catches());
        assertEquals(List.of(near), link.outside());
    }

    @Test
    void jelloPortalNamesAreNotShownAsGivenNames() {
        assertNull(PortalLinker.givenName("Portal to The Nether"));
        assertNull(PortalLinker.givenName("Portal"));
        assertEquals("Home gate", PortalLinker.givenName("Home gate"));
        assertEquals("−1200", PortalLinker.number(-1200));
    }
}
