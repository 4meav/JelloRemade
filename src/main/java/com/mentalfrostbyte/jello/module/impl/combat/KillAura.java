package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M1's.
 * Upstream: module.impl.combat.KillAura.
 * <p>Stub note: dropped .addObserver(...).
 * <p>Stub note: dropped an anonymous override (isHidden etc.).
 */
@InDevelopment
public class KillAura extends Module {
	public KillAura() {
		super(ModuleCategory.COMBAT, "KillAura", "Automatically attacks entities");
		this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Single", "Switch", "Multi", "Multi2"));
		this.registerSetting(new ModeSetting("Autoblock Mode", "Autoblock Mode", 0, "None", "NCP", "Basic1", "Basic2", "Basic3", "Vanilla"));
		this.registerSetting(new NumberSetting<>("Unblock Rate", "Unlock Ticks for Vanilla AutoBlock mode.", 0, 0, 2, 1));
		this.registerSetting(new ModeSetting("Sort Mode", "Sort Mode", 0, "Range", "Health", "Angle", "Armor", "Prev Range"));
		this.registerSetting(new ModeSetting("Rotation Mode",
			"The way you will look at entities",
			0,
			"NCP",
			"AAC", "Smooth",
			"LockView", "Test",
			"Test2", "JelloAI", "None"));
		this.registerSetting(new BooleanSetting("Use Rotation Speed", "Max rotation change per tick.", true));
		this.registerSetting(new NumberSetting<>("Rotation Speed", "Max rotation change per tick.", 6.0F, 6.0F, 360, 6F));
		this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F));
		this.registerSetting(new NumberSetting<>("Min CPS", "Min CPS value", 8.0F, 1.0F, 20.0F, 1.0F));
		this.registerSetting(new NumberSetting<>("Max CPS", "Max CPS value", 8.0F, 1.0F, 20.0F, 1.0F));
		this.registerSetting(new BooleanSetting("Interact autoblock", "Send interact packet when blocking", true));
		this.registerSetting(new BooleanSetting("HitEvent", "Change the hit event (vanilla autoblock?legit)", true));
		this.registerSetting(new BooleanSetting("Players", "Hit players", true));
		this.registerSetting(new BooleanSetting("Animals", "Hit animals", false));
		this.registerSetting(new BooleanSetting("Monsters", "Hit monsters", false));
		this.registerSetting(new BooleanSetting("Invisible", "Hit invisible entites", true));
		this.registerSetting(new BooleanSetting("Raytrace", "Helps the aura become more legit", true));
		this.registerSetting(new BooleanSetting("Cooldown", "Use attack cooldown (1.9+)", false));
		this.registerSetting(new BooleanSetting("No swing", "Hit without swinging", false));
		this.registerSetting(new BooleanSetting("Disable on death", "Disable on death", true));
		this.registerSetting(new BooleanSetting("Through walls", "Target entities through walls", true));
		this.registerSetting(new BooleanSetting("Silent", "Silent rotations", true));
		this.registerSetting(new BooleanSetting("ESP", "ESP on targets", true));
		this.registerSetting(new ColorSetting("ESP Color", "The render color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
	}
}
