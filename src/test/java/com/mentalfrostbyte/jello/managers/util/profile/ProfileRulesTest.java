package com.mentalfrostbyte.jello.managers.util.profile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileRulesTest {
    @Test
    void exactHostsMatchOnAnyPortAndIgnoreCase() {
        assertTrue(ProfileRules.matches("mc.hypixel.net", "mc.hypixel.net"));
        assertTrue(ProfileRules.matches("mc.hypixel.net", "MC.Hypixel.NET"));
        assertTrue(ProfileRules.matches("mc.hypixel.net", "mc.hypixel.net:25565"));
        assertTrue(ProfileRules.matches("mc.hypixel.net", "mc.hypixel.net:25566"));
        assertTrue(ProfileRules.matches("mc.hypixel.net", "mc.hypixel.net."));
        assertFalse(ProfileRules.matches("mc.hypixel.net", "hypixel.net"));
        assertFalse(ProfileRules.matches("mc.hypixel.net", "mc.hypixel.net.evil.com"));
    }

    @Test
    void aRuleWithAPortMatchesOnlyThatPort() {
        assertTrue(ProfileRules.matches("play.example.net:25566", "play.example.net:25566"));
        assertFalse(ProfileRules.matches("play.example.net:25566", "play.example.net"));
        // 25565 is the same as no port, on either side.
        assertTrue(ProfileRules.matches("play.example.net:25565", "play.example.net"));
        assertTrue(ProfileRules.matches("play.example.net", "play.example.net:25565"));
    }

    @Test
    void wildcards() {
        assertTrue(ProfileRules.matches("*.hypixel.net", "mc.hypixel.net"));
        assertTrue(ProfileRules.matches("*.hypixel.net", "a.b.hypixel.net:25565"));
        assertTrue(ProfileRules.matches("*.hypixel.net", "hypixel.net"), "*.x also means x itself");
        assertFalse(ProfileRules.matches("*.hypixel.net", "nothypixel.net"));
        assertFalse(ProfileRules.matches("*.hypixel.net", "hypixel.net.evil.com"));
        assertTrue(ProfileRules.matches("play.*.net", "play.example.net"));
        assertTrue(ProfileRules.matches("*", "anything.example"));
        assertFalse(ProfileRules.matches("*", ProfileRules.SINGLEPLAYER));
    }

    @Test
    void singleplayerIsItsOwnTarget() {
        assertTrue(ProfileRules.matches("singleplayer", ProfileRules.SINGLEPLAYER));
        assertTrue(ProfileRules.matches("Singleplayer", ProfileRules.SINGLEPLAYER));
        assertFalse(ProfileRules.matches("singleplayer", "singleplayer.example.net"));
        assertFalse(ProfileRules.matches("mc.hypixel.net", ProfileRules.SINGLEPLAYER));
    }

    @Test
    void blankAndBadRulesAreRefused() {
        assertNull(ProfileRules.normalizeRule(null));
        assertNull(ProfileRules.normalizeRule("  "));
        assertNull(ProfileRules.normalizeRule(":25565"));
        assertNull(ProfileRules.normalizeRule("two words"));
        assertNull(ProfileRules.normalizeRule("http://x/y"));
        assertEquals("mc.hypixel.net", ProfileRules.normalizeRule(" MC.hypixel.net.:25565 "));
        assertFalse(ProfileRules.matches("", "mc.hypixel.net"));
    }

    @Test
    void theMostSpecificRuleWins() {
        List<String> rules = List.of("*", "*.hypixel.net", "mc.hypixel.net");
        assertEquals("mc.hypixel.net", ProfileRules.bestMatch(rules, "mc.hypixel.net"));
        assertEquals("*.hypixel.net", ProfileRules.bestMatch(rules, "eu.hypixel.net"));
        assertEquals("*", ProfileRules.bestMatch(rules, "example.org"));
        assertNull(ProfileRules.bestMatch(List.of("*.hypixel.net"), "example.org"));
        assertTrue(ProfileRules.specificity("a.b") > ProfileRules.specificity("*.long.example.net"));
    }

    @Test
    void anUntouchedProfileWritesOnlyTheOldFields() {
        Profile profile = new Profile().loadFromJson(json("{\"modConfig\": {\"mods\": []}, \"name\": \"Default\"}"));
        JsonObject saved = profile.saveToJson(new JsonObject());
        assertEquals(json("{\"modConfig\": {\"mods\": []}, \"name\": \"Default\"}"), saved);
    }

    @Test
    void serverRulesAndModulesOnlyRoundTrip() {
        Profile profile = new Profile().loadFromJson(json("""
                {"modConfig": {}, "name": "PvP", "servers": ["*.Hypixel.net", "singleplayer", "", 3, "*.hypixel.net"],
                 "modulesOnly": true}
                """));
        assertEquals(List.of("*.hypixel.net", "singleplayer"), profile.servers, "normalized, bad and duplicate rules dropped");
        assertTrue(profile.modulesOnly);

        Profile again = new Profile().loadFromJson(profile.saveToJson(new JsonObject()));
        assertEquals(profile.servers, again.servers);
        assertTrue(again.modulesOnly);

        Profile odd = new Profile().loadFromJson(json("{\"name\": \"x\", \"servers\": \"mc.hypixel.net\", \"modulesOnly\": \"yes\"}"));
        assertTrue(odd.servers.isEmpty());
        assertFalse(odd.modulesOnly);
    }

    @Test
    void duplicateCopiesSettingsButNotServerRules() {
        Profile profile = new Profile().loadFromJson(json("""
                {"modConfig": {"mods": [{"name": "Fly", "enabled": true}]}, "name": "Mining", "servers": ["mc.hypixel.net"],
                 "modulesOnly": true}
                """));
        Profile copy = profile.duplicate("Mining Copy 1");
        assertEquals("Mining Copy 1", copy.profileName);
        assertEquals(profile.moduleConfig, copy.moduleConfig);
        assertNotSame(profile.moduleConfig, copy.moduleConfig);
        assertTrue(copy.servers.isEmpty());
        assertTrue(copy.modulesOnly);
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
