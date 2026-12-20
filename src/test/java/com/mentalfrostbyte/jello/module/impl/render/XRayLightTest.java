package com.mentalfrostbyte.jello.module.impl.render;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which blocks XRay draws at full light. */
class XRayLightTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void off() {
        XRay.active = null;
    }

    @Test
    void theListedBlocksAreBrightOnlyWhileXRayIsOn() {
        XRay xray = new XRay();
        assertFalse(XRay.drawsBright(Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState()), "XRay off: normal light");
        XRay.active = xray;
        assertTrue(XRay.drawsBright(Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState()));
        assertTrue(XRay.drawsBright(Blocks.ANCIENT_DEBRIS.defaultBlockState()));
        assertFalse(XRay.drawsBright(Blocks.DEEPSLATE.defaultBlockState()), "not in the list");
        assertFalse(XRay.drawsBright(Blocks.CHEST.defaultBlockState()), "not in the list");
    }

    /** A config load sets the enabled flag without onEnable: XRay must still know it is on (and off). */
    @Test
    void aConfigLoadSetsWhetherItIsOn() {
        XRay xray = new XRay();
        XRay.active = xray;
        xray.initialize();
        assertNull(XRay.active, "loaded as off");
    }
}
