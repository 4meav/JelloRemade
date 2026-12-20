package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.HoleHud;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.KillFeed;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A client-mode switch at runtime (the mode-select screen, {@code mode legit} in a capture) leaves nothing of the old list running. */
class ModeSwitchTest {

    /** Registry-backed settings (ItemListSetting, BlockListSetting, ...) read BuiltInRegistries in module constructors. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Set<String> hudIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (SigmaHudElement element : HudRegistry.all()) {
            ids.add(element.id());
        }
        return ids;
    }

    @Test
    void jelloOnlyHudElementsGoOnASwitchToLegit() {
        ModuleRegistry.create(ClientMode.LEGIT);
        Set<String> legit = hudIds();

        ModuleRegistry.create(ClientMode.JELLO);
        Set<String> jello = hudIds();
        Set<String> jelloOnly = new LinkedHashSet<>(jello);
        jelloOnly.removeAll(legit);
        for (String id : List.of("jello.killfeed", "jello.killstats", "jello.hole")) {
            assertTrue(jelloOnly.contains(id), id + " is a Jello-only element");
        }

        ModuleRegistry.create(ClientMode.LEGIT);
        Set<String> left = new HashSet<>(hudIds());
        left.retainAll(jelloOnly);
        assertEquals(Set.of(), left, "Jello-only HUD elements left after the switch to Jello Legit");
        assertEquals(legit, hudIds());

        // and they come back with Jello
        ModuleRegistry.create(ClientMode.JELLO);
        assertEquals(jello, new LinkedHashSet<>(hudIds()));
    }

    @Test
    void sharedModulesKeepTheirElementForTheNewInstance() {
        ModuleRegistry.create(ClientMode.JELLO);
        SigmaHudElement before = HudRegistry.get("sigma.compass");
        assertNotNull(before);

        ModuleRegistry.create(ClientMode.LEGIT);
        SigmaHudElement after = HudRegistry.get("sigma.compass");
        assertNotNull(after, "Compass is in both modes");
        assertNotSame(before, after);
    }

    @Test
    void aSwitchTurnsTheOldModulesOff() {
        // What Client.setupClient does: reset the old manager, then build the new mode's list in a new one.
        ModuleManager jello = new ModuleManager();
        jello.register(ClientMode.JELLO);
        KillFeed killFeed = jello.getModuleByClass(KillFeed.class);
        HoleHud hole = jello.getModuleByClass(HoleHud.class); // Graphs came to Jello Legit in beta 5
        killFeed.setState(true);
        hole.setState(true);
        assertTrue(HudRegistry.get("jello.killstats").isVisible(), "the session card shows while Kill Feed is on");

        jello.reset();
        ModuleManager legit = new ModuleManager();
        legit.register(ClientMode.LEGIT);

        assertFalse(killFeed.isEnabled());
        assertFalse(hole.isEnabled());
        assertNull(legit.getModuleByClass(KillFeed.class));
        assertNull(HudRegistry.get("jello.killstats"));
        assertNull(HudRegistry.get("jello.killfeed"));
        assertNull(HudRegistry.get("jello.hole"));
        legit.reset();
    }

    /** How many listeners the bus, the chat hooks and the totem counter hold. */
    private static int listeners() throws ReflectiveOperationException {
        int count = 0;
        for (Object each : ((Map<?, ?>) read(EventBus.class, "LISTENERS")).values()) {
            count += Array.getLength(each);
        }
        Class<?> chat = Class.forName("com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatFeed");
        return count + ((List<?>) read(chat, "LISTENERS")).size() + ((List<?>) read(chat, "FILTERS")).size()
                + ((List<?>) read(TotemPops.class, "LISTENERS")).size();
    }

    private static Object read(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    @Test
    void buildingTheModulesAgainLeavesNoOldCopyListening() throws ReflectiveOperationException {
        // Build a module makes the whole list again each time it adds one.
        ModuleManager manager = new ModuleManager();
        manager.register(ClientMode.JELLO);
        int before = listeners();
        manager.register(ClientMode.JELLO);
        manager.register(ClientMode.LEGIT);
        manager.register(ClientMode.JELLO);
        assertEquals(before, listeners());
        manager.reset();
    }

    static class Helper {
        int updates;

        @EventTarget
        void onUpdate(EventUpdate event) {
            this.updates++;
        }
    }

    /** Puts a helper on the bus while on, as modules with listeners of their own do. */
    static class Ticker extends Module {
        final Helper helper = new Helper();
        int updates;
        int disables;

        Ticker(String name) {
            super(ModuleCategory.MISC, name, name);
        }

        @EventTarget
        void onUpdate(EventUpdate event) {
            this.updates++;
        }

        @Override
        public void onEnable() {
            EventBus.register(this.helper);
        }

        @Override
        public void onDisable() {
            this.disables++;
            EventBus.unregister(this.helper);
        }
    }

    static class Modes extends ModuleWithModuleSettings {
        Modes(Module... modes) {
            super(ModuleCategory.MOVEMENT, "Modes", "Modes", modes);
        }
    }

    @Test
    void resetTurnsModulesAndModesOffAndTakesTheirListenersOffTheBus() {
        Ticker ticker = new Ticker("Ticker");
        Ticker first = new Ticker("First");
        Ticker second = new Ticker("Second");
        Modes modes = new Modes(first, second);
        ModuleManager manager = new ModuleManager();
        manager.registerModules(List.of(ticker, modes));
        ticker.setState(true);
        modes.setState(true);
        assertTrue(first.isEnabled(), "the selected mode is on with its parent");

        // Without a world the parent puts its mode on the bus without onEnable, so only the mode itself listens.
        EventBus.call(new EventUpdate());
        assertEquals(1, ticker.updates);
        assertEquals(1, ticker.helper.updates);
        assertEquals(1, first.updates);

        manager.reset();
        EventBus.call(new EventUpdate());
        assertEquals(1, ticker.updates);
        assertEquals(1, ticker.helper.updates, "onDisable took the helper off the bus");
        assertEquals(1, first.updates);
        assertFalse(ticker.isEnabled());
        assertFalse(modes.isEnabled());
        assertFalse(first.isEnabled());
        assertEquals(1, ticker.disables);
        assertEquals(1, first.disables);
        assertEquals(0, second.disables, "a mode that was off is not turned off again");
        assertTrue(manager.getModules().isEmpty());
    }
}
