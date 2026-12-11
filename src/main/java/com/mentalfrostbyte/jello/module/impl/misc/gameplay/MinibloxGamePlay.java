package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of GamePlay): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.gameplay.MinibloxGamePlay.
 * <p>Stub note: the AutoBuy settings were static fields of upstream {@code gameplay.miniblox.AutoBuy}.
 */
@InDevelopment
public class MinibloxGamePlay extends Module {
	public MinibloxGamePlay() {
		super(ModuleCategory.MISC, "Miniblox", "Gameplay for Miniblox");
		this.registerSetting(new BooleanSetting("FriendAccept", "Automatically accept friend requests", false));
		this.registerSetting(new BooleanSetting(
			"AutoVote",
			"Automatically vote on the skywars gamemode poll",
			true
			));
		this.registerSetting(new BooleanSetting(
			"Compatibility",
			"Makes GamePlay compatible with the archived Miniblox Translation Layer by 7GrandDadPGN",
			false
			));
		this.registerSetting(new BooleanSetting(
			"Use custom username",
			"Check this custom username instead of your session/Minecraft account's username?",
			false
			));
		this.registerSetting(new InputSetting(
			"Username (if custom username enabled)",
			"Your Miniblox username",
			""
			));
		this.registerSetting(new ModeSetting(
			"Mode",
			"Mode to vote on Skywars",
			"Insane (2)",
			"Normal (1)",
			"Insane (2)"
			));
		this.registerSetting(new BooleanSetting("AutoBuy", "Automatically buys stuff", false));
		this.registerSetting(new BooleanSetting("Armor", "Buy & Upgrade armor?", true));
		this.registerSetting(new BooleanSetting("Chainmail Armor", "", false));
		this.registerSetting(new BooleanSetting("Iron Armor", "", true));
		this.registerSetting(new BooleanSetting("Diamond Armor", "", true));
		this.registerSetting(new BooleanSetting("Sword", "Buy & Upgrade swords?", true));
		this.registerSetting(new BooleanSetting("Stone Sword", "Stone", false));
		this.registerSetting(new BooleanSetting("Iron Sword", "Iron", true));
		this.registerSetting(new BooleanSetting("Diamond Sword", "Diamond", true));
		this.registerSetting(new BooleanSetting("Upgrades", "Buy upgrades?", true));
		this.registerSetting(new BooleanSetting("Sharpness", "", true));
		this.registerSetting(new BooleanSetting("Protection", "", true));
		this.registerSetting(new BooleanSetting("Haste", "", true));
		this.registerSetting(new BooleanSetting("Heal Pool", "", true));
		this.registerSetting(new BooleanSetting("Forge", "", true));
	}
}
