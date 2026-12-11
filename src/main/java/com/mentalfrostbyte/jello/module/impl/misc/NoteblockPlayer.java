package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.NoteblockPlayer.
 */
@InDevelopment
public class NoteblockPlayer extends Module {
	public NoteblockPlayer() {
		super(ModuleCategory.MISC, "NoteblockPlayer", "Plays noteblocks! Needs NBS files in sigma5/nbs");
	}
}
