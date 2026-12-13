package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import net.minecraft.network.chat.Component;

import java.util.List;

/** Implemented by {@code EntityRenderState} through a mixin: extra lines drawn above a name tag (LevelHead, Team View). */
public interface NameLinesHolder {
	List<Component> sigma$getNameLines();

	void sigma$setNameLines(List<Component> lines);
}
