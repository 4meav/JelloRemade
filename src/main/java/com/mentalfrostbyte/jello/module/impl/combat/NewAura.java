package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.NewAura.
 * <p>Stub note: dropped an anonymous override (isHidden etc.).
 */
@InDevelopment
public class NewAura extends Module {
	public NewAura() {
		super(ModuleCategory.COMBAT, "NewAura", "Attacks entities.");
		this.registerSetting(new ModeSetting("Sort mode", "In what order should entities be sorted in?", 0, "Range", "Health", "Armor", "Ticks"));
		this.registerSetting(new ModeSetting("Click mode", "What should be the clicking mode?", 0, "CPS", "1.9"));
		this.registerSetting(new NumberSetting<>("Min CPS", "Minimal CPS?", 10L, 1L, 20L, 1.0f));
		this.registerSetting(new NumberSetting<>("Max CPS", "Maximal CPS?", 11L, 2L, 21L, 1.0f));
		this.registerSetting(new BooleanSetting("Delay patterns", "", false));
		this.registerSetting(new NumberSetting<>("Delay pattern 1", "", 90, 0, 700, 1));
		this.registerSetting(new NumberSetting<>("Delay pattern 2", "", 110, 0, 700, 1));
		this.registerSetting(new NumberSetting<>("Delay pattern 3", "", 130, 0, 700, 1));
		this.registerSetting(new NumberSetting<>("Search range", "What should be the search range for entities?", 4, 1, 7, 0.1f));
		this.registerSetting(new NumberSetting<>("Attack range", "What should be the attack range for entities?", 3.4f, 1, 6, 0.1f));
		this.registerSetting(new BooleanSetting("Players", "Should aura attack players?", true));
		this.registerSetting(new BooleanSetting("Monsters", "Should aura target monsters?", false));
		this.registerSetting(new BooleanSetting("Animals", "Should aura target animals?", false));
		this.registerSetting(new BooleanSetting("Invisibles", "Should aura target invisible entities?", false));
		this.registerSetting(new BooleanSetting("Through walls", "Should aura attack entities through walls?", false));
		this.registerSetting(new BooleanSetting("Raycast", "Should aura raycast a line to each target?", true));
		this.registerSetting(new BooleanSetting("Keep sprint", "Should aura keep sprinting while attacking?", false));
		this.registerSetting(new BooleanSetting("Sprint fix", "Should sprint be fixed? (disables Keep sprint)", true));
	}
}
