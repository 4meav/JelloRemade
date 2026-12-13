package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.sdhq.eventBus.EventBus;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Module presets: profile key binds, server lookup, auto-switch and restore, "modules only" loads. */
class ProfilePresetsTest {
    static class Nuker extends Module {
        Nuker() {
            super(ModuleCategory.WORLD, "Nuker", "Breaks blocks");
            this.registerSetting(new NumberSetting<Float>("Range", "Range", 4.0F, 1.0F, 6.0F, 0.1F));
        }
    }

    static class Aura extends Module {
        Aura() {
            super(ModuleCategory.COMBAT, "Aura", "Attacks");
            this.addLegacyName("KillAura");
            this.registerSetting(new NumberSetting<Float>("Range", "Range", 3.0F, 1.0F, 6.0F, 0.1F));
        }
    }

    private final Nuker nuker = new Nuker();
    private final Aura aura = new Aura();

    @TempDir
    Path profileDir;

    @AfterEach
    void cleanBus() {
        EventBus.unregister(this.nuker);
        EventBus.unregister(this.aura);
    }

    private ModuleManager manager() {
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.of(this.nuker, this.aura));
        return manager;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    // ---- key binds ----

    @Test
    void profileBindsSaveLoadAndFollowRenames() {
        KeyManager keys = new KeyManager(false);
        keys.bindModule("key.keyboard.r", this.nuker);
        keys.bindProfile("key.keyboard.m", "Mining");
        keys.bindProfile("ctrl+key.keyboard.p", "PvP");
        assertEquals("key.keyboard.m", keys.getKeybindForProfile("mining"), "profile names ignore case");
        assertEquals("ctrl+key.keyboard.p", keys.getKeybindForProfile("PvP"));
        assertEquals(KeyManager.BindType.PROFILE, keys.getBindedObjects("key.keyboard.m").getFirst().getKeybindType());

        keys.bindProfile("key.keyboard.n", "MINING");
        assertEquals("key.keyboard.n", keys.getKeybindForProfile("Mining"), "a profile has one key");
        assertTrue(keys.getBindedObjects("key.keyboard.m").isEmpty());

        keys.renameProfile("Mining", "Digging");
        assertNull(keys.getKeybindForProfile("Mining"));
        assertEquals("key.keyboard.n", keys.getKeybindForProfile("Digging"));

        JsonObject config = new JsonObject();
        keys.getKeybindsJSONObject(config);
        assertTrue(config.toString().contains("{\"type\":\"profile\",\"target\":\"Digging\",\"keyName\":\"key.keyboard.n\""), config.toString());

        KeyManager loaded = new KeyManager(false);
        loaded.load(config, name -> name.equals("Nuker") ? this.nuker : null);
        assertEquals("key.keyboard.n", loaded.getKeybindForProfile("Digging"));
        assertEquals("ctrl+key.keyboard.p", loaded.getKeybindForProfile("PvP"));
        assertEquals("key.keyboard.r", loaded.getKeybindFor(this.nuker), "module binds unchanged");

        loaded.unbindProfile("pvp");
        assertNull(loaded.getKeybindForProfile("PvP"));
        assertEquals("key.keyboard.r", loaded.getKeybindFor(this.nuker));
    }

    @Test
    void aProfileBindSharingAModuleKeyDoesBoth() {
        KeyManager keys = new KeyManager(false);
        keys.bindModule("key.keyboard.r", this.nuker);
        keys.bindProfile("key.keyboard.r", "Mining");
        List<KeyManager.BindType> types = new ArrayList<>();
        keys.getBindedObjects("key.keyboard.r").forEach(bound -> types.add(bound.getKeybindType()));
        assertEquals(List.of(KeyManager.BindType.MODULE, KeyManager.BindType.PROFILE), types);
    }

    @Test
    void anUnboundProfileKeyIsIgnored() {
        KeyManager keys = new KeyManager(false);
        keys.bindProfile(KeyManager.UNBOUND, "Mining");
        keys.bindProfile(null, "PvP");
        assertNull(keys.getKeybindForProfile("Mining"));
        assertNull(keys.getKeybindForProfile("PvP"));
    }

    // ---- server lookup ----

    @Test
    void theMostSpecificServerRuleWins() {
        ProfileManager profiles = new ProfileManager(this.profileDir);
        Profile any = profile("Any", "*");
        Profile network = profile("Network", "*.hypixel.net");
        Profile lobby = profile("Lobby", "mc.hypixel.net");
        Profile solo = profile("Solo", "singleplayer");
        for (Profile profile : List.of(any, network, lobby, solo, profile("Plain"))) {
            profiles.listOnly(profile);
        }
        assertSame(lobby, profiles.findForServer("MC.hypixel.net:25565"));
        assertSame(network, profiles.findForServer("eu.hypixel.net"));
        assertSame(any, profiles.findForServer("example.org"));
        assertSame(solo, profiles.findForServer(ProfileRules.SINGLEPLAYER));

        ProfileManager none = new ProfileManager(this.profileDir);
        none.listOnly(profile("Default"));
        assertNull(none.findForServer("mc.hypixel.net"), "no rules: auto-switch stays off");
    }

    private static Profile profile(String name, String... servers) {
        Profile profile = new Profile(name, new JsonObject());
        profile.servers.addAll(List.of(servers));
        return profile;
    }

    // ---- auto-switch ----

    /** A profile list that records switches. */
    static class FakeProfiles implements ProfileAutoSwitch.Profiles {
        final List<Profile> all = new ArrayList<>();
        final List<String> switches = new ArrayList<>();
        @Nullable Profile current;
        boolean enabled = true;

        FakeProfiles(Profile... profiles) {
            this.all.addAll(List.of(profiles));
            this.current = profiles[0];
        }

        @Override
        public @Nullable Profile current() {
            return this.enabled ? this.current : null;
        }

        @Override
        public @Nullable Profile byName(String name) {
            return this.all.stream().filter(profile -> profile.profileName.equalsIgnoreCase(name)).findFirst().orElse(null);
        }

        @Override
        public @Nullable Profile forServer(String target) {
            Profile best = null;
            for (Profile profile : this.all) {
                if (ProfileRules.bestMatch(profile.servers, target) != null) {
                    best = profile;
                }
            }
            return best;
        }

        @Override
        public void load(Profile profile) {
            this.current = profile;
        }

        @Override
        public void toast(Profile profile, String reason) {
            this.switches.add(profile.profileName + " (" + reason + ")");
        }

        void switchTo(Profile profile, String reason) {
            this.load(profile);
            this.toast(profile, reason);
        }
    }

    @Test
    void joiningAMatchingServerSwitchesAndLeavingRestores() {
        Profile normal = profile("Default");
        Profile pvp = profile("PvP", "*.hypixel.net");
        FakeProfiles profiles = new FakeProfiles(normal, pvp);
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        auto.onJoin("mc.hypixel.net");
        assertSame(pvp, profiles.current, "switched at the join");
        assertTrue(profiles.switches.isEmpty(), "the toast waits for the world");
        auto.onWorldShown();
        auto.onWorldShown();
        assertEquals(List.of("PvP (Joined mc.hypixel.net)"), profiles.switches, "one toast");
        auto.onLeave();
        assertSame(normal, profiles.current);
        assertEquals(List.of("PvP (Joined mc.hypixel.net)", "Default (Left mc.hypixel.net)"), profiles.switches);
    }

    @Test
    void leavingRestoresAlsoAfterAManualSwitchOnTheServer() {
        Profile normal = profile("Default");
        Profile pvp = profile("PvP", "*.hypixel.net");
        Profile build = profile("Build");
        FakeProfiles profiles = new FakeProfiles(normal, pvp, build);
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        auto.onJoin("mc.hypixel.net");
        auto.onWorldShown();
        profiles.switchTo(build, "Keybind");
        auto.onLeave();
        assertSame(normal, profiles.current, "the server's profiles stay with the server");

        // Back on the pre-join profile by hand: nothing to restore.
        auto.onJoin("mc.hypixel.net");
        profiles.switchTo(normal, "Keybind");
        int switches = profiles.switches.size();
        auto.onLeave();
        assertEquals(switches, profiles.switches.size());
    }

    @Test
    void noRuleOrSameProfileChangesNothing() {
        Profile normal = profile("Default", "singleplayer");
        Profile pvp = profile("PvP", "*.hypixel.net");
        FakeProfiles profiles = new FakeProfiles(normal, pvp);
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        auto.onJoin("example.org");
        auto.onWorldShown();
        auto.onLeave();
        auto.onJoin(ProfileRules.SINGLEPLAYER);
        auto.onWorldShown();
        auto.onLeave();
        auto.onJoin(null);
        auto.onLeave();
        assertTrue(profiles.switches.isEmpty());
        assertSame(normal, profiles.current);
    }

    @Test
    void aSecondMatchingJoinStillRestoresTheFirstProfile() {
        Profile normal = profile("Default");
        Profile pvp = profile("PvP", "*.hypixel.net");
        Profile solo = profile("Solo", "singleplayer");
        FakeProfiles profiles = new FakeProfiles(normal, pvp, solo);
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        // A join without a leave in between (a server transfer, a missed disconnect).
        auto.onJoin("mc.hypixel.net");
        auto.onJoin(ProfileRules.SINGLEPLAYER);
        assertSame(solo, profiles.current);
        auto.onWorldShown();
        assertEquals(List.of("Solo (Singleplayer)"), profiles.switches, "only the last join's toast");
        auto.onLeave();
        assertSame(normal, profiles.current);
        assertEquals("Default (Left singleplayer)", profiles.switches.getLast());
    }

    @Test
    void offWhileProfilesAreOff() {
        Profile normal = profile("Default");
        Profile pvp = profile("PvP", "*.hypixel.net");
        FakeProfiles profiles = new FakeProfiles(normal, pvp);
        profiles.enabled = false;
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        auto.onJoin("mc.hypixel.net");
        auto.onLeave();
        assertTrue(profiles.switches.isEmpty(), "Classic or no mode picked: never switches");
    }

    @Test
    void aDeletedPreviousProfileIsNotRestored() {
        Profile normal = profile("Default");
        Profile pvp = profile("PvP", "*.hypixel.net");
        FakeProfiles profiles = new FakeProfiles(normal, pvp);
        ProfileAutoSwitch auto = new ProfileAutoSwitch(profiles);

        auto.onJoin("mc.hypixel.net");
        profiles.all.remove(normal);
        auto.onLeave();
        assertSame(pvp, profiles.current);
    }

    // ---- modules only ----

    @Test
    void modulesOnlyTakesOnOffFromTheProfileAndKeepsSettings() {
        ModuleManager manager = this.manager();
        manager.load(json("""
                {"mods": [{"name": "Nuker", "enabled": false, "options": [{"name": "Range", "value": 5.5}]},
                          {"name": "Aura", "enabled": true, "options": [{"name": "Range", "value": 4.2}]}]}
                """));
        assertTrue(this.aura.isEnabled());

        // The profile turns Nuker on (and has other settings); Aura is missing, so it goes off.
        JsonObject merged = manager.withEnabledFrom(json("""
                {"mods": [{"name": "Nuker", "enabled": true, "options": [{"name": "Range", "value": 1.0}]}]}
                """));
        manager.load(merged);
        assertTrue(this.nuker.isEnabled());
        assertFalse(this.aura.isEnabled());
        assertEquals(5.5F, this.nuker.getNumberValueBySettingName("Range"), 1e-6);
        assertEquals(4.2F, this.aura.getNumberValueBySettingName("Range"), 1e-6);
    }

    @Test
    void modulesOnlyReadsOldNamesButPrefersTheCurrentName() {
        ModuleManager manager = this.manager();
        JsonObject merged = manager.withEnabledFrom(json("""
                {"mods": [{"name": "Aura", "enabled": false}, {"name": "KillAura", "enabled": true}]}
                """));
        assertFalse(enabledIn(merged, "Aura"));

        merged = manager.withEnabledFrom(json("{\"mods\": [{\"name\": \"KillAura\", \"enabled\": true}]}"));
        assertTrue(enabledIn(merged, "Aura"));

        merged = manager.withEnabledFrom(null);
        assertFalse(enabledIn(merged, "Aura"));
        assertFalse(enabledIn(merged, "Nuker"));
    }

    private static boolean enabledIn(JsonObject config, String module) {
        JsonArray mods = config.getAsJsonArray("mods");
        for (JsonElement element : mods) {
            if (module.equals(element.getAsJsonObject().get("name").getAsString())) {
                return element.getAsJsonObject().get("enabled").getAsBoolean();
            }
        }
        throw new AssertionError(module + " missing from " + config);
    }
}
