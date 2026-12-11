package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.CubecraftGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.FuncraftGameplay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.HypixelGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.JartexGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.MineplexGamePlay;
import com.mentalfrostbyte.jello.module.impl.misc.gameplay.MinibloxGamePlay;
import com.mentalfrostbyte.jello.module.settings.impl.*;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.GamePlay.
 * <p>Stub note: dropped .addObserver(...).
 */
@InDevelopment
public class GamePlay extends ModuleWithModuleSettings {
	public GamePlay() {
		super(ModuleCategory.MISC, "GamePlay", "Manage your gameplay experience just for you.", new HypixelGamePlay(), new CubecraftGamePlay(), new MineplexGamePlay(), new MinibloxGamePlay(), new FuncraftGameplay(), new JartexGamePlay());
		this.registerSetting(new BooleanSetting("AutoL", "Automatically says L when you kill a player", true));
		this.registerSetting(new ModeSetting("AutoL Mode", "AutoL Mode", 0, "Basic", "Miniblox", "Sigmeme", "Penshen"));
		this.registerSetting(new InputSetting("First character", "The characters your sentences will start with.", ""));
		this.registerSetting(new BooleanSetting("AutoGG", "Automatically say gg at the end of the game", true));
		this.registerSetting(new BooleanSetting("Auto Join", "Automatically joins another game", true));
		this.registerSetting(new NumberSetting<>("Auto Join delay", "Seconds before joining a new game", 4.0F, 1.0F, 10.0F, 1.0F));
	}
}
