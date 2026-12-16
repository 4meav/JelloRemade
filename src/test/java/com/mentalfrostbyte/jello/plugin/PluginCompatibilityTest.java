package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.plugin.api.JelloPluginApi;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginCompatibilityTest {
    private static PluginInfo plugin(int api, String minJello) {
        return new PluginInfo("test-plugin", "Test", "1.0.0", "", List.of(), api, false, false, minJello, null, null, null);
    }

    @Test
    void currentApiRuns() {
        assertNull(PluginManager.checkCompatible(plugin(JelloPluginApi.VERSION, null)));
        assertNull(PluginManager.checkCompatible(plugin(JelloPluginApi.VERSION, "6.0.0")));
    }

    @Test
    void missingApiIsRefused() {
        assertNotNull(PluginManager.checkCompatible(plugin(0, null)));
    }

    @Test
    void newerApiNeedsNewerJello() {
        String reason = PluginManager.checkCompatible(plugin(JelloPluginApi.VERSION + 1, null));
        assertNotNull(reason);
        assertTrue(reason.startsWith("Needs a newer Jello"), reason);
    }

    @Test
    void newerMinJelloIsRefused() {
        assertNotNull(PluginManager.checkCompatible(plugin(JelloPluginApi.VERSION, "99.0.0")));
        assertNotNull(PluginManager.checkCompatible(plugin(JelloPluginApi.VERSION, "not a version")));
    }
}
