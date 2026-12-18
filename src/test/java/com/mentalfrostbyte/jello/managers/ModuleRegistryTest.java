package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleRegistryTest {

	/** Registry-backed settings (ItemListSetting, BlockListSetting, ...) read BuiltInRegistries in module constructors. */
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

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
		assertEquals(shared + 195, ModuleRegistry.create(ClientMode.JELLO).size()); // beta 5: +1 elytra, +8 modules-a, +11 modules-b; module fixes merged the restyles and BossBar into their tweaks; + EntityCulling, RedstoneLens
		assertEquals(shared + 5, ModuleRegistry.create(ClientMode.CLASSIC).size()); // + ChatCleaner and LightOverlay (beta 5)
	}

	@Test
	void excludedAndDroppedModulesAreAbsent() {
		Set<String> names = new HashSet<>();
		for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
			names.add(module.getName());
		}
		for (String absent : List.of("ServerCrasher", "Spammer", "Jargon", "StaffRepealer", "PortalGodMode",
				"Auto32k", "FastBow", "Regen", "InfiniteAura", "FakeLag", "ChatFilter", "FPSBooster", "GameIdler", "NewAura")) {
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
		Module sprint = ModuleRegistry.create(ClientMode.JELLO).stream().filter(m -> m.getName().equals("AutoSprint")).findFirst().orElseThrow();
		assertEquals(List.of("Sprint"), sprint.getLegacyNames());
	}

	/**
	 * Mode names are unique within each module. (Phase 0 also required every module to be {@code @InDevelopment};
	 * Phase 1 lanes remove the annotation from modules that work, so that check is gone.)
	 */
	@Test
	void modeNamesAreUnique() {
		for (ClientMode mode : ClientMode.values()) {
			for (Module module : ModuleRegistry.create(mode)) {
				if (module instanceof ModuleWithModuleSettings parent) {
					Set<String> modeNames = new HashSet<>();
					for (Module m : parent.moduleArray) {
						assertTrue(modeNames.add(m.getName()), mode + ": " + module.getName() + ": duplicate mode " + m.getName());
					}
				}
			}
		}
	}
}
