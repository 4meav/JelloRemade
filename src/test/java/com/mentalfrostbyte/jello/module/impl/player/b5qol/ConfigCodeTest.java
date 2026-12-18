package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigCodeTest {
    static class KillAura extends Module {
        KillAura() {
            super(ModuleCategory.COMBAT, "KillAura", "Attacks entities");
            this.registerSetting(new NumberSetting<Float>("Range", "Reach", 3.7F, 2.8F, 8.0F, 0.01F));
            this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Single", "Switch", "Multi"));
            this.registerSetting(new BooleanSetting("Players", "Target players", true));
            this.registerSetting(new InputSetting("Name", "Name", "Jello"));
            this.registerSetting(new StringListSetting("Friends", "Friends", "a"));
            this.registerSetting(new ColorSetting("Color", "Color", 0xFF00FF00));
            this.registerSetting(new KeybindSetting("Hold key", "Hold to use"));
            this.registerSetting(new SubOptionSetting("Sub", "Sub", false,
                    new BooleanSetting("Child", "Child", false),
                    new NumberSetting<Float>("Amount", "Amount", 1F, 0F, 10F, 1F)));
        }
    }

    static class Sprint extends Module {
        Sprint() {
            super(ModuleCategory.MOVEMENT, "Sprint", "Sprints");
            this.registerSetting(new BooleanSetting("Omni", "All directions", false));
        }
    }

    static class VanillaFly extends Module {
        VanillaFly() {
            super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla fly");
            this.registerSetting(new NumberSetting<Float>("Speed", "Speed", 1F, 0.1F, 5F, 0.1F));
        }
    }

    static class Fly extends ModuleWithModuleSettings {
        Fly(VanillaFly vanilla) {
            super(ModuleCategory.MOVEMENT, "Fly", "Fly", vanilla);
        }
    }

    private static Function<String, Module> lookup(Module... modules) {
        Map<String, Module> map = new LinkedHashMap<>();
        for (Module module : modules) {
            map.put(module.getName(), module);
        }
        return map::get;
    }

    /** A code for a hand-set KillAura (on, changed range, mode, colour, group, free text and a hold key) and Sprint. */
    private static ConfigCode.Payload sample(boolean keybinds) {
        KillAura aura = new KillAura();
        aura.settingMap.get("Range").currentValue = 4.2F;
        aura.settingMap.get("Mode").currentValue = "Multi";
        aura.settingMap.get("Name").currentValue = "someone";
        aura.settingMap.get("Hold key").currentValue = "key.keyboard.r";
        ((ColorSetting) aura.settingMap.get("Color")).rainbow = true;
        SubOptionSetting sub = (SubOptionSetting) aura.settingMap.get("Sub");
        sub.currentValue = true;
        ((NumberSetting<?>) sub.getSubSettings().get(1)).currentValue = 7F;
        JsonObject auraEntry = aura.buildUpModuleData(new JsonObject());
        auraEntry.addProperty("enabled", true);

        Sprint sprint = new Sprint();
        JsonObject sprintEntry = sprint.buildUpModuleData(new JsonObject());
        sprintEntry.addProperty("enabled", true);

        Sprint unused = new Sprint();
        JsonObject unusedEntry = unused.buildUpModuleData(new JsonObject());

        Map<String, ConfigCode.ModuleState> modules = new LinkedHashMap<>();
        modules.put("KillAura", ConfigCodeValues.exportModule(aura, auraEntry, keybinds));
        modules.put("Sprint", ConfigCodeValues.exportModule(sprint, sprintEntry, keybinds));
        assertNull(ConfigCodeValues.exportModule(unused, unusedEntry, keybinds), "an off module at defaults is left out");
        Map<String, String> binds = keybinds ? Map.of("KillAura", "key.keyboard.k") : Map.of();
        return new ConfigCode.Payload(ConfigCode.Mode.JELLO, "Bedwars", modules, binds, 0);
    }

    @Test
    void roundTripKeepsOnlyChangedSettingsAndNeverFreeText() {
        ConfigCode.Payload payload = sample(true);
        String code = ConfigCode.encode(payload);
        assertTrue(code.startsWith("JELLO1:"));
        assertTrue(code.matches("JELLO1:[A-Za-z0-9_-]+\\.[0-9a-f]{8}"), code);

        ConfigCode.Result result = ConfigCode.decode(code);
        assertNull(result.error());
        ConfigCode.Payload read = result.payload();
        assertNotNull(read);
        assertEquals(ConfigCode.Mode.JELLO, read.mode());
        assertEquals("Bedwars", read.name());
        assertEquals(0, read.unknown());
        assertEquals(Map.of("KillAura", "key.keyboard.k"), read.keybinds());

        ConfigCode.ModuleState aura = read.modules().get("KillAura");
        assertTrue(aura.on());
        assertEquals(Set.of("Range", "Mode", "Color", "Hold key", "Sub"), aura.settings().keySet(), "defaults, names and friends stay out");
        assertEquals(4.2F, aura.settings().get("Range").getAsFloat());
        assertEquals("Multi", aura.settings().get("Mode").getAsString());
        assertTrue(read.modules().get("Sprint").on());
        assertTrue(read.modules().get("Sprint").settings().isEmpty());

        // Into fresh modules, through the profile entry the import builds.
        KillAura fresh = new KillAura();
        Sprint sprint = new Sprint();
        ConfigCodeImport.Preview preview = ConfigCodeImport.preview(read, ConfigCode.Mode.JELLO, lookup(fresh, sprint), m -> null, n -> false);
        assertEquals(0, preview.leftOut());
        assertEquals(List.of("KillAura", "Sprint"), preview.turnsOn());
        JsonObject entry = ConfigCodeValues.importModule(fresh, preview.kept().get(fresh), true).entry();
        fresh.initialize(entry);
        assertEquals(4.2F, fresh.settingMap.get("Range").currentValue);
        assertEquals("Multi", fresh.settingMap.get("Mode").currentValue);
        assertEquals("Jello", fresh.settingMap.get("Name").currentValue, "free text keeps its default");
        assertEquals("key.keyboard.r", fresh.settingMap.get("Hold key").currentValue);
        assertTrue(((ColorSetting) fresh.settingMap.get("Color")).rainbow);
        SubOptionSetting sub = (SubOptionSetting) fresh.settingMap.get("Sub");
        assertEquals(true, sub.currentValue);
        assertEquals(7F, sub.getSubSettings().get(1).currentValue);
    }

    @Test
    void withoutKeybindsNoKeysGoOutAndNoneComeIn() {
        ConfigCode.Payload read = ConfigCode.decode(ConfigCode.encode(sample(false))).payload();
        assertNotNull(read);
        assertTrue(read.keybinds().isEmpty());
        assertFalse(read.modules().get("KillAura").settings().containsKey("Hold key"));

        ConfigCode.Payload withKeys = ConfigCode.decode(ConfigCode.encode(sample(true))).payload();
        KillAura fresh = new KillAura();
        JsonObject entry = ConfigCodeValues.importModule(fresh, withKeys.modules().get("KillAura"), false).entry();
        fresh.initialize(entry);
        assertEquals(KeybindSetting.UNBOUND, fresh.settingMap.get("Hold key").currentValue, "unticked: the code's keys are not used");
    }

    @Test
    void aTamperedOrCutCodeIsDamaged() {
        String code = ConfigCode.encode(sample(true));
        int dot = code.lastIndexOf('.');
        char c = code.charAt(dot - 3);
        String tampered = code.substring(0, dot - 3) + (c == 'A' ? 'B' : 'A') + code.substring(dot - 2);
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(tampered).error());

        String badCheck = code.substring(0, code.length() - 1) + (code.endsWith("0") ? "1" : "0");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(badCheck).error());
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(code.substring(0, dot)).error(), "no checksum");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(code.substring(0, code.length() - 3)).error(), "checksum cut");
    }

    @Test
    void truncatedBase64WithItsOwnChecksumIsStillDamaged() {
        String code = ConfigCode.encode(sample(true));
        String body = code.substring("JELLO1:".length(), code.lastIndexOf('.'));
        String cut = body.substring(0, body.length() / 2);
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(withCheck(cut)).error());
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(withCheck(body.substring(0, body.length() - 1) + "=")).error());
    }

    @Test
    void whitespaceFromChatOrTheClipboardIsIgnored() {
        String code = ConfigCode.encode(sample(true));
        String broken = "  " + code.substring(0, 20) + "\n" + code.substring(20, 40) + " \r\n" + code.substring(40) + "\t";
        assertNull(ConfigCode.decode(broken).error());
    }

    @Test
    void notACode() {
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode(null).error());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("   ").error());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("hello there").error());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("JELLO:abc.00000000").error());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("jello1:abc.00000000").error());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("JELLO0:abc.00000000").error());
    }

    @Test
    void aNewerVersionSaysSo() {
        ConfigCode.Result result = ConfigCode.decode("JELLO2:abc.00000000");
        assertEquals(ConfigCode.Error.NEWER_VERSION, result.error());
        assertEquals(2, result.detail());
        // The JSON's own version, under a JELLO1 prefix.
        ConfigCode.Result inner = ConfigCode.decode(pack("{\"v\":3,\"mode\":\"jello\",\"name\":\"x\",\"modules\":{}}"));
        assertEquals(ConfigCode.Error.NEWER_VERSION, inner.error());
        assertEquals(3, inner.detail());
    }

    @Test
    void anOversizedCodeIsTooLong() {
        String code = "JELLO1:" + "A".repeat(ConfigCode.MAX_CODE_CHARS) + ".00000000";
        ConfigCode.Result result = ConfigCode.decode(code);
        assertEquals(ConfigCode.Error.TOO_LONG, result.error());
        assertEquals(code.length(), result.detail());
        assertEquals(ConfigCode.Error.NOT_A_CODE, ConfigCode.decode("x".repeat(ConfigCode.MAX_CODE_CHARS + 5)).error());
    }

    @Test
    void aZipBombStopsAtTheUnpackedCap() {
        String json = "{\"v\":1,\"mode\":\"jello\",\"name\":\"" + " ".repeat(ConfigCode.MAX_UNPACKED_BYTES) + "\",\"modules\":{}}";
        String code = pack(json);
        assertTrue(code.length() < ConfigCode.MAX_CODE_CHARS, "small when packed");
        assertEquals(ConfigCode.Error.UNPACKS_TOO_BIG, ConfigCode.decode(code).error());
    }

    @Test
    void strictJsonOnly() {
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{v:1,'name':'x'}")).error(), "lenient syntax");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{\"v\":1,\"v\":1}")).error(), "duplicate key");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{\"v\":1} {}")).error(), "trailing data");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("[1]")).error(), "not an object");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{\"v\":1,\"x\":" + "[".repeat(40) + "]".repeat(40) + "}")).error(), "too deep");
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{\"v\":1,\"x\":NaN}")).error());
        assertEquals(ConfigCode.Error.DAMAGED, ConfigCode.decode(pack("{\"name\":\"x\"}")).error(), "no version");
    }

    @Test
    void unknownFieldsAreIgnoredAndCounted() {
        String json = "{\"v\":1,\"mode\":\"jello\",\"name\":\"Pvp\",\"future\":{\"a\":1},\"modules\":{"
                + "\"Sprint\":{\"on\":true,\"colour\":\"red\",\"settings\":{\"Omni\":true}},"
                + "\"KillAura\":{\"on\":\"yes\",\"settings\":{\"Range\":99,\"Mode\":\"Nope\",\"Players\":false,\"Name\":\"x\",\"Ghost\":1}}},"
                + "\"keybinds\":{\"Sprint\":\"key.keyboard.v\",\"KillAura\":\"rm -rf\"}}";
        ConfigCode.Result result = ConfigCode.decode(pack(json));
        assertNull(result.error());
        ConfigCode.Payload payload = result.payload();
        // "future", "colour", KillAura's "on", and the bad key name.
        assertEquals(4, payload.unknown());
        assertEquals(Map.of("Sprint", "key.keyboard.v"), payload.keybinds());
        assertFalse(payload.modules().get("KillAura").on());

        KillAura aura = new KillAura();
        Sprint sprint = new Sprint();
        ConfigCodeImport.Preview preview = ConfigCodeImport.preview(payload, ConfigCode.Mode.JELLO, lookup(aura, sprint), m -> null, n -> false);
        // Range out of range, an unknown mode, free text, an unknown setting.
        assertEquals(4, preview.leftOut());
        aura.initialize(ConfigCodeValues.importModule(aura, payload.modules().get("KillAura"), true).entry());
        assertEquals(3.7F, aura.settingMap.get("Range").currentValue);
        assertEquals("Single", aura.settingMap.get("Mode").currentValue);
        assertEquals(false, aura.settingMap.get("Players").currentValue);
        assertEquals("Jello", aura.settingMap.get("Name").currentValue);
    }

    @Test
    void crossModeImportSkipsJelloModulesInLegitAndLockedOnes() {
        Map<String, ConfigCode.ModuleState> modules = new LinkedHashMap<>();
        modules.put("KillAura", new ConfigCode.ModuleState(true, Map.of("Range", new JsonPrimitive(4)), Map.of()));
        modules.put("Fly", new ConfigCode.ModuleState(true, Map.of(), Map.of("Vanilla", Map.of("Speed", new JsonPrimitive(3)))));
        modules.put("Sprint", new ConfigCode.ModuleState(true, Map.of("Omni", new JsonPrimitive(true)), Map.of()));
        modules.put("Scaffold", new ConfigCode.ModuleState(false, Map.of(), Map.of()));
        ConfigCode.Payload payload = new ConfigCode.Payload(ConfigCode.Mode.JELLO, "Bedwars", modules,
                Map.of("Sprint", "key.keyboard.v", "KillAura", "key.keyboard.r"), 0);
        payload = ConfigCode.decode(ConfigCode.encode(payload)).payload();

        Sprint sprint = new Sprint();
        Module scaffold = new Module(ModuleCategory.WORLD, "Scaffold", "Places blocks") {
        };
        ConfigCodeImport.Preview legit = ConfigCodeImport.preview(payload, ConfigCode.Mode.LEGIT, lookup(sprint, scaffold),
                m -> m == scaffold ? "Hypixel" : null, n -> n.equalsIgnoreCase("bedwars"));
        assertEquals("Bedwars 2", legit.name());
        assertTrue(legit.renamed());
        assertEquals(List.of("Sprint"), legit.turnsOn());
        assertEquals(List.of(
                new ConfigCodeImport.Skip("KillAura", ConfigCodeImport.Reason.NOT_IN_MODE, null),
                new ConfigCodeImport.Skip("Fly", ConfigCodeImport.Reason.NOT_IN_MODE, null),
                new ConfigCodeImport.Skip("Scaffold", ConfigCodeImport.Reason.LOCKED, "Hypixel")), legit.skipped());
        assertEquals(Map.of(sprint, "key.keyboard.v"), legit.binds(), "no bind for a skipped module");
        JsonObject config = legit.moduleConfig(false);
        assertEquals(1, config.getAsJsonArray("mods").size());

        VanillaFly vanilla = new VanillaFly();
        Fly fly = new Fly(vanilla);
        ConfigCodeImport.Preview jello = ConfigCodeImport.preview(payload, ConfigCode.Mode.JELLO, lookup(sprint, scaffold, fly),
                m -> "Hypixel", n -> false);
        assertEquals(List.of(new ConfigCodeImport.Skip("KillAura", ConfigCodeImport.Reason.NOT_IN_VERSION, null)), jello.skipped(),
                "locks only apply in Legit");
        fly.initialize(ConfigCodeValues.importModule(fly, jello.kept().get(fly), true).entry());
        assertEquals(3F, vanilla.settingMap.get("Speed").currentValue, "a mode's settings come through");

        ConfigCode.Payload onlyJello = new ConfigCode.Payload(ConfigCode.Mode.JELLO, "x",
                Map.of("KillAura", modules.get("KillAura"), "Fly", modules.get("Fly")), Map.of(), 0);
        ConfigCodeImport.Preview none = ConfigCodeImport.preview(onlyJello, ConfigCode.Mode.LEGIT, lookup(sprint), m -> null, n -> false);
        assertTrue(none.nothingWorks());
        assertTrue(none.onlyModeSkips());
    }

    @Test
    void namesAreCleanedCappedAndMadeUnique() {
        assertEquals("ab c.d", ConfigCode.cleanName(" a/b\n\n c..d§ "));
        assertEquals(ConfigCode.DEFAULT_NAME, ConfigCode.cleanName("::"));
        assertEquals(ConfigCode.MAX_NAME, ConfigCode.cleanName("x".repeat(80)).length());
        String unique = ConfigCodeImport.uniqueName("y".repeat(32), n -> n.equals("y".repeat(32)));
        assertEquals("y".repeat(30) + " 2", unique);
        assertEquals("A 3", ConfigCodeImport.uniqueName("A", n -> n.equals("A") || n.equals("A 2")));
    }

    @Test
    void codeValuesAreCheckedAgainstTheLiveSetting() {
        KillAura aura = new KillAura();
        int[] counts = {0, 0};
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Name"), new JsonPrimitive("x"), true, counts), "free text never comes in");
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Friends"), new com.google.gson.JsonArray(), true, counts));
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Range"), new JsonPrimitive(1.0), true, counts), "below the minimum");
        assertNotNull(ConfigCodeValues.importValue(aura.settingMap.get("Range"), new JsonPrimitive(8.0), true, counts));
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Players"), new JsonPrimitive("true"), true, counts));
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Hold key"), new JsonPrimitive("key.keyboard.r"), false, counts));
        assertNull(ConfigCodeValues.importValue(aura.settingMap.get("Hold key"), new JsonPrimitive("http://x"), true, counts));
        JsonElement color = ConfigCodeValues.importValue(aura.settingMap.get("Color"), new JsonPrimitive(0xFFFFFFFFL), true, counts).get("value");
        assertEquals(-1, color.getAsInt());
    }

    /** A JELLO1 code around arbitrary JSON, with a valid checksum. */
    private static String pack(String json) {
        Deflater deflater = new Deflater();
        deflater.setInput(json.getBytes(StandardCharsets.UTF_8));
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        return withCheck(Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray()));
    }

    private static String withCheck(String body) {
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.US_ASCII));
        return "JELLO1:" + body + "." + String.format("%08x", crc.getValue());
    }
}
