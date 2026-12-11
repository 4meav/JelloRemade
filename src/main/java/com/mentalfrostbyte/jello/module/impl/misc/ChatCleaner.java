package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.ChatCleaner.
 * <p>Renamed from "ChatCleaner" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class ChatCleaner extends Module {
	public ChatCleaner() {
		super(ModuleCategory.MISC, "BetterChat", "Cleans chat in atempt to avoid spam on anarchy servers");
		this.addLegacyName("ChatCleaner");
	}
}
