package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleRegistryTest {

	@Test
	void everyModeBuildsWithUniqueNames() {
		for (ClientMode mode : ClientMode.values()) {
			List<Module> modules = ModuleRegistry.create(mode);
			Set<String> names = new HashSet<>();
			for (Module module : modules) {
				assertTrue(names.add(module.getName()), mode + ": duplicate module name " + module.getName());
			}
		}
	}

	@Test
	void modeSpecificModules() {
		int shared = ModuleRegistry.create(ClientMode.NOADDONS).size();
		assertEquals(shared + 14, ModuleRegistry.create(ClientMode.JELLO).size());
		assertEquals(shared + 3, ModuleRegistry.create(ClientMode.CLASSIC).size());
	}

	@Test
	void excludedAndDroppedModulesAreAbsent() {
		Set<String> names = new HashSet<>();
		for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
			names.add(module.getName());
		}
		for (String absent : List.of("ServerCrasher", "Spammer", "Jargon", "StaffRepealer", "PortalGodMode",
				"Auto32k", "FastBow", "Regen", "InfiniteAura", "FakeLag", "ChatFilter", "FPSBooster", "GameIdler")) {
			assertFalse(names.contains(absent), absent);
		}
		for (String present : List.of("KillAura", "Fly", "ESP", "Waypoints", "AutoEat", "FreeLook", "Zoom", "NoRender")) {
			assertTrue(names.contains(present), present);
		}
	}

	/** A legacy name must not be another module's name, or old configs would load into the wrong module. */
	@Test
	void legacyNamesAreUnambiguous() {
		for (ClientMode mode : ClientMode.values()) {
			List<Module> modules = ModuleRegistry.create(mode);
			Set<String> names = new HashSet<>();
			for (Module module : modules) {
				names.add(module.getName());
			}
			Set<String> legacy = new HashSet<>();
			for (Module module : modules) {
				for (String old : module.getLegacyNames()) {
					assertFalse(names.contains(old), mode + ": legacy name " + old + " of " + module.getName() + " is a module name");
					assertTrue(legacy.add(old), mode + ": legacy name " + old + " used twice");
				}
			}
		}
		Module sprint = ModuleRegistry.create(ClientMode.JELLO).stream().filter(m -> m.getName().equals("Sprint")).findFirst().orElseThrow();
		assertEquals(List.of("AutoSprint"), sprint.getLegacyNames());
	}

	/** Phase 0 stubs: every module and every mode is {@code @InDevelopment}, so nothing half-ported can be enabled. */
	@Test
	void everyStubIsInDevelopment() {
		for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
			assertTrue(module.getClass().isAnnotationPresent(InDevelopment.class), module.getName());
			if (module instanceof ModuleWithModuleSettings parent) {
				Set<String> modeNames = new HashSet<>();
				for (Module mode : parent.moduleArray) {
					assertTrue(mode.getClass().isAnnotationPresent(InDevelopment.class), module.getName() + "/" + mode.getName());
					assertTrue(modeNames.add(mode.getName()), module.getName() + ": duplicate mode " + mode.getName());
				}
			}
		}
	}
}
