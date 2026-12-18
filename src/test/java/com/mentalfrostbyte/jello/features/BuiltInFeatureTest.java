package com.mentalfrostbyte.jello.features;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class BuiltInFeatureTest {
    @Test
    void onUnlessTheConfigSaysOff() {
        JsonObject config = JsonParser.parseString("{\"features\": {\"orbit\": false, \"spotify\": \"no\"}}").getAsJsonObject();
        assertTrue(BuiltInFeature.wantedIn(config, "studio"));
        assertFalse(BuiltInFeature.wantedIn(config, "orbit"));
        // Anything but a boolean counts as never set: on.
        assertTrue(BuiltInFeature.wantedIn(config, "spotify"));
        assertTrue(BuiltInFeature.wantedIn(new JsonObject(), "orbit"));
    }

    @Test
    void theSwitchesLiveUnderFeatures() {
        JsonObject config = new JsonObject();
        assertNull(BuiltInFeature.features(config, false));
        BuiltInFeature.features(config, true).addProperty("studio", false);
        assertEquals("{\"features\":{\"studio\":false}}", config.toString());
        assertFalse(BuiltInFeature.wantedIn(config, "studio"));
    }

    @Test
    void idsAndNamesAreFixed() {
        assertEquals("studio", BuiltInFeature.STUDIO.id());
        assertEquals("orbit", BuiltInFeature.ORBIT.id());
        assertEquals("spotify", BuiltInFeature.SPOTIFY.id());
        assertEquals("Jello Orbit", BuiltInFeature.ORBIT.title());
    }
}
