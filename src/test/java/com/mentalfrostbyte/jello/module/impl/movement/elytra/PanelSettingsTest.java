package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.ElytraSettings;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link ElytraSettings}: the module's six flight settings behind {@link ElytraFlight#settings()}. */
class PanelSettingsTest {
    private final NumberSetting<Float> cruise = new NumberSetting<>("Cruise height", "", ElytraSettings.CRUISE_HEIGHT.byDefault(),
            ElytraSettings.CRUISE_HEIGHT.min(), ElytraSettings.CRUISE_HEIGHT.max(), ElytraSettings.CRUISE_HEIGHT.step());
    private final BooleanSetting fireworks = new BooleanSetting("Allow fireworks", "", ElytraSettings.ALLOW_FIREWORKS);
    private final NumberSetting<Float> spare = new NumberSetting<>("Keep spare", "", ElytraSettings.KEEP_SPARE.byDefault(),
            ElytraSettings.KEEP_SPARE.min(), ElytraSettings.KEEP_SPARE.max(), ElytraSettings.KEEP_SPARE.step());
    private final BooleanSetting swap = new BooleanSetting("Swap spare elytra", "", ElytraSettings.SWAP_SPARE_ELYTRA);
    private final NumberSetting<Float> land = new NumberSetting<>("Land below", "", ElytraSettings.LAND_BELOW.byDefault(),
            ElytraSettings.LAND_BELOW.min(), ElytraSettings.LAND_BELOW.max(), ElytraSettings.LAND_BELOW.step());
    private final ModeSetting nether = new ModeSetting("Nether", "", ElytraSettings.NETHER.ordinal(), "Refuse", "Above roof only", "Inside too");
    private final PanelSettings settings = new PanelSettings(this.cruise, this.fireworks, this.spare, this.swap, this.land, this.nether);

    @Test
    void numbersClampAndRoundToTheirStep() {
        assertEquals(35, ElytraSettings.CRUISE_HEIGHT.snap(37));
        assertEquals(40, ElytraSettings.CRUISE_HEIGHT.snap(38));
        assertEquals(20, ElytraSettings.CRUISE_HEIGHT.snap(3));
        assertEquals(120, ElytraSettings.CRUISE_HEIGHT.snap(500));
        assertEquals(0, ElytraSettings.KEEP_SPARE.snap(-2));
        assertEquals(16, ElytraSettings.KEEP_SPARE.snap(17));
        assertEquals(42, ElytraSettings.LAND_BELOW.snap(42));
    }

    @Test
    void withoutTheAutopilotItIsTheDefaultsAndNothingChanges() {
        ElytraSettings none = ElytraSettings.NONE;
        assertSame(none, ElytraFlight.IDLE.settings());
        assertFalse(none.available());
        none.setCruiseHeight(100);
        none.setAllowFireworks(false);
        none.setNether(ElytraSettings.Nether.REFUSE);
        assertEquals(40, none.cruiseHeight());
        assertTrue(none.allowFireworks());
        assertEquals(4, none.keepSpare());
        assertTrue(none.swapSpareElytra());
        assertEquals(20, none.landBelow());
        assertEquals(ElytraSettings.Nether.ABOVE_ROOF_ONLY, none.nether());
    }

    @Test
    void theModulesDefaultsAreTheFacades() {
        assertTrue(this.settings.available());
        assertEquals(ElytraSettings.NONE.cruiseHeight(), this.settings.cruiseHeight());
        assertEquals(ElytraSettings.NONE.allowFireworks(), this.settings.allowFireworks());
        assertEquals(ElytraSettings.NONE.keepSpare(), this.settings.keepSpare());
        assertEquals(ElytraSettings.NONE.swapSpareElytra(), this.settings.swapSpareElytra());
        assertEquals(ElytraSettings.NONE.landBelow(), this.settings.landBelow());
        assertEquals(ElytraSettings.NONE.nether(), this.settings.nether());
        assertEquals("Above roof only", this.nether.getCurrentValue());
    }

    @Test
    void aChangeHereIsAChangeOnThePanelAndTheOtherWayRound() {
        List<String> heard = new ArrayList<>();
        this.cruise.addObserver(s -> heard.add(s.getName()));
        this.nether.addObserver(s -> heard.add(s.getName()));

        this.settings.setCruiseHeight(63);
        assertEquals(65.0F, this.cruise.getCurrentValue());
        this.settings.setAllowFireworks(false);
        assertFalse(this.fireworks.getCurrentValue());
        this.settings.setKeepSpare(99);
        assertEquals(16.0F, this.spare.getCurrentValue());
        this.settings.setSwapSpareElytra(false);
        assertFalse(this.swap.getCurrentValue());
        this.settings.setLandBelow(1);
        assertEquals(5.0F, this.land.getCurrentValue());
        this.settings.setNether(ElytraSettings.Nether.REFUSE);
        assertEquals("Refuse", this.nether.getCurrentValue());
        // the panel's observers hear it, as when the panel changes it
        assertEquals(List.of("Cruise height", "Nether"), heard);

        this.cruise.setCurrentValue(90.0F);
        this.nether.setCurrentValue("Above roof only");
        this.fireworks.setCurrentValue(true);
        assertEquals(90, this.settings.cruiseHeight());
        assertEquals(ElytraSettings.Nether.ABOVE_ROOF_ONLY, this.settings.nether());
        this.settings.setNether(ElytraSettings.Nether.INSIDE_TOO);
        assertEquals("Inside too", this.nether.getCurrentValue());
        assertEquals(ElytraSettings.Nether.INSIDE_TOO, this.settings.nether());
        assertTrue(this.settings.allowFireworks());
    }
}
