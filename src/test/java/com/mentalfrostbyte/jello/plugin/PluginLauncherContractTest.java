package com.mentalfrostbyte.jello.plugin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.plugin.api.JelloPluginApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the launcher builds against: plugins-state.json, -Djello.plugins.off and the API range in fabric.mod.json. */
class PluginLauncherContractTest {
    @TempDir
    Path dir;

    @Test
    void stateFileHasTheLauncherShape() throws IOException {
        Path file = dir.resolve("sigma5").resolve(PluginStateFile.FILE_NAME);
        PluginStateFile.write(file, PluginStateFile.toJson(JelloPluginApi.VERSION, List.of(
                new PluginStateFile.Entry("a", PluginStateFile.stateName(LoadedPlugin.State.RUNNING, true), null),
                new PluginStateFile.Entry("b", PluginStateFile.stateName(LoadedPlugin.State.SAFE_MODE, false), null),
                new PluginStateFile.Entry("c", PluginStateFile.stateName(LoadedPlugin.State.FAILED, false),
                        PluginStateFile.errorLine(new IllegalStateException("boom\n  at line two"), "starting")),
                new PluginStateFile.Entry("d", PluginStateFile.stateName(LoadedPlugin.State.INCOMPATIBLE, false), "Needs a newer Jello."),
                new PluginStateFile.Entry("e", PluginStateFile.stateName(LoadedPlugin.State.NOT_IN_MODE, false), "ignored"))));

        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(JelloPluginApi.VERSION, root.get("pluginApi").getAsInt());
        JsonObject plugins = root.getAsJsonObject("plugins");
        assertEquals(Set.of("a", "b", "c", "d", "e"), plugins.keySet());
        assertEquals("running", plugins.getAsJsonObject("a").get("state").getAsString());
        assertEquals("off", plugins.getAsJsonObject("b").get("state").getAsString());
        assertEquals("failed", plugins.getAsJsonObject("c").get("state").getAsString());
        assertEquals("IllegalStateException: boom at line two (while starting)", plugins.getAsJsonObject("c").get("error").getAsString());
        assertEquals("incompatible", plugins.getAsJsonObject("d").get("state").getAsString());
        assertEquals("Needs a newer Jello.", plugins.getAsJsonObject("d").get("error").getAsString());
        assertEquals("off", plugins.getAsJsonObject("e").get("state").getAsString());
        assertFalse(plugins.getAsJsonObject("a").has("error"));
        assertFalse(plugins.getAsJsonObject("e").has("error"), "error only for failed and incompatible");

        try (Stream<Path> files = Files.list(file.getParent())) {
            assertEquals(List.of(file), files.toList(), "no temp file left behind");
        }
    }

    @Test
    void stateFileIsRewrittenWhenAStateChanges() throws IOException {
        Path file = dir.resolve(PluginStateFile.FILE_NAME);
        PluginStateFile.write(file, PluginStateFile.toJson(1, List.of(new PluginStateFile.Entry("a", "running", null))));
        PluginStateFile.write(file, PluginStateFile.toJson(1, List.of(new PluginStateFile.Entry("a", "failed", "X: y"))));
        JsonObject a = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("plugins").getAsJsonObject("a");
        assertEquals("failed", a.get("state").getAsString());
        assertEquals("X: y", a.get("error").getAsString());
    }

    @Test
    void longErrorsAreCut() {
        String line = PluginStateFile.errorLine(new RuntimeException("x".repeat(1000)), null);
        assertEquals(300, line.length());
        assertTrue(line.startsWith("RuntimeException: xxx"));
    }

    @Test
    void offListIsParsed() {
        assertEquals(List.of("a", "b-c", "d"), List.copyOf(PluginManager.parseIds(" a, b-c,,d ,")));
        assertTrue(PluginManager.parseIds(null).isEmpty());
        assertTrue(PluginManager.parseIds("").isEmpty());
    }

    @Test
    void offListSavesPluginsAsOff() {
        JsonObject config = new JsonObject();
        Set<String> off = PluginManager.parseIds("jello-example-plugin");
        assertTrue(PluginManager.enabledIn(config, "jello-example-plugin"), "a new plugin is on");

        assertTrue(PluginManager.applyStartOff(config, "jello-example-plugin", off));
        assertFalse(PluginManager.applyStartOff(config, "other", off));

        assertFalse(PluginManager.enabledIn(config, "jello-example-plugin"));
        assertTrue(PluginManager.enabledIn(config, "other"));
        assertFalse(config.getAsJsonObject("plugins").getAsJsonObject("jello-example-plugin").get("enabled").getAsBoolean());
        assertFalse(config.getAsJsonObject("plugins").has("other"), "plugins not named are left alone");
    }

    @Test
    void fabricModJsonHasTheApiRange() throws IOException {
        Path modJson = Path.of("src", "main", "resources", "fabric.mod.json");
        JsonObject range = JsonParser.parseString(Files.readString(modJson)).getAsJsonObject()
                .getAsJsonObject("custom").getAsJsonObject("jello:pluginApi");
        assertEquals(JelloPluginApi.VERSION, range.get("version").getAsInt());
        assertEquals(JelloPluginApi.MIN_SUPPORTED, range.get("minSupported").getAsInt());
    }
}
