package com.mentalfrostbyte.jello.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every {@link SigmaHudElement}, in registration order (C8). Client thread only. */
public final class HudRegistry {
	private static final Map<String, SigmaHudElement> ELEMENTS = new LinkedHashMap<>();

	private HudRegistry() {
	}

	/** Throws if another element already uses {@code element.id()}. */
	public static void register(SigmaHudElement element) {
		SigmaHudElement previous = ELEMENTS.putIfAbsent(element.id(), element);
		if (previous != null && previous != element) {
			throw new IllegalArgumentException("Duplicate HUD element id: " + element.id());
		}
	}

	public static void unregister(String id) {
		ELEMENTS.remove(id);
	}

	public static SigmaHudElement get(String id) {
		return ELEMENTS.get(id);
	}

	/** Unmodifiable snapshot. */
	public static List<SigmaHudElement> all() {
		return Collections.unmodifiableList(new ArrayList<>(ELEMENTS.values()));
	}
}
