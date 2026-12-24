package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JelloHubTest {
    @Test
    void theMostUsedPlacesComeFirstAndEvenOnesKeepTheirOrder() {
        assertEquals(List.of("music", "mine", "goto", "farm"),
                HubUse.sorted(List.of("mine", "goto", "music", "farm"), Map.of("music", 3)));
    }

    @Test
    void everyMenuRowOpensThePageItsTabsStartWith() {
        for (HubPage.Section section : HubPage.Section.values()) {
            if (section == HubPage.Section.MAP) {
                assertNull(section.first(), "the map opens full screen");
                assertTrue(HubPage.tabs(section).isEmpty());
            } else {
                assertEquals(section.first(), HubPage.tabs(section).getFirst(), section.name());
            }
        }
    }
}
