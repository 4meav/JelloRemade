package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/** Collects the extra lines modules want above a name tag, lowest first. Called while render state is extracted. */
public final class NameLines {
	private NameLines() {
	}

	public static List<Component> collect(Entity entity) {
		LevelHead levelHead = LevelHead.active();
		TeamView teamView = TeamView.active();
		if (levelHead == null && teamView == null) {
			return List.of();
		}
		List<Component> lines = new ArrayList<>(2);
		if (levelHead != null) {
			Component line = levelHead.lineFor(entity);
			if (line != null) {
				lines.add(line);
			}
		}
		if (teamView != null) {
			Component marker = teamView.markerFor(entity);
			if (marker != null) {
				lines.add(marker);
			}
		}
		return lines;
	}
}
