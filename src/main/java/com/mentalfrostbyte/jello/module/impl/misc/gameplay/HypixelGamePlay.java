package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (mode of GamePlay): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.gameplay.HypixelGamePlay.
 */
@InDevelopment
public class HypixelGamePlay extends Module {
	public HypixelGamePlay() {
		super(ModuleCategory.MISC, "Hypixel", "Gameplay for Hypixel");
		this.registerSetting(new BooleanSetting("FriendAccept", "Automatically accept friend requests", false));
		this.registerSetting(new BooleanSetting("Hide infos", "Hide scoreboard server informations & date when ingame", false));
	}
}
